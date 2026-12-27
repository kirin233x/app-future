import { errorManager } from '@kit.AbilityKit';
import { fileIo } from '@kit.CoreFileKit';
import { hiAppEvent, hilog } from '@kit.PerformanceAnalysisKit';
import BuildProfile from 'BuildProfile';
import { AppHost } from './host/AppHost';

/** 与 Android / iOS 相同的崩溃文件格式，见 docs/modules/bridge.md */
interface CrashFile {
  source: string;
  kind: string;
  type: string;
  message: string;
  stack: string;
  time: number;
}

/** Kuikly 渲染层回调里的 JSON（ExceptionTracker.ohos） */
interface KotlinError {
  name?: string;
  message?: string;
  stack?: string;
}

const MAX_STACK = 20000;

/**
 * 鸿蒙崩溃捕获。只负责把现场写成文件（filesDir/crash/<时间>.json），脱敏、合并、上报都在共享层 CrashReporter。
 * - Kuikly 页面异常：渲染层已拦下，进程继续运行，写完立即让共享层导入
 * - ArkTS 未捕获异常：注册了观察者后系统不再结束进程，同样立即导入
 * - 原生崩溃（包括协程里没捕获的 Kotlin 异常，Kotlin/Native 会直接终止进程）与卡死：进程内来不及处理，
 *   由系统在下次启动后通过 hiAppEvent 告知
 */
export class CrashCatcher {
  private static dir: string = '';
  private static installed: boolean = false;

  /** EntryAbility.onCreate 第一行调用 */
  static install(filesDir: string): void {
    CrashCatcher.dir = `${filesDir}/crash`;
    // Ability 重建而进程还在时会再次调用，重复注册会让同一个错误记两次
    if (CrashCatcher.installed) {
      return;
    }
    CrashCatcher.installed = true;
    CrashCatcher.markLaunch(filesDir);
    try {
      errorManager.on('error', {
        // 同一个错误系统先后回调两个方法；onException 能拿到结构化的错误，这里只打日志避免记两次
        onUnhandledException: (message: string) => {
          CrashCatcher.print(message);
        },
        onException: (e: Error) => {
          CrashCatcher.write('ohos', 'FATAL', e.name, e.message, e.stack ?? '', Date.now());
          CrashCatcher.importNow();
        },
      });
    } catch (e) {
      hilog.warn(0x30, 'CarAI', '%{public}s', 'errorManager unavailable');
    }
    CrashCatcher.watchSystemEvents();
  }

  /** 连续几次没有启动成功，由共享层的 LaunchGuard 还原或清零。必须在初始化任何 SDK 之前，否则 SDK 崩溃时数不到 */
  private static markLaunch(filesDir: string): void {
    const dir = `${filesDir}/launch`;
    const path = `${dir}/failures`;
    try {
      if (!fileIo.accessSync(dir)) {
        fileIo.mkdirSync(dir);
      }
      const count = fileIo.accessSync(path) ? parseInt(fileIo.readTextSync(path)) || 0 : 0;
      const file = fileIo.openSync(path, fileIo.OpenMode.READ_WRITE | fileIo.OpenMode.CREATE | fileIo.OpenMode.TRUNC);
      fileIo.writeSync(file.fd, `${count + 1}`);
      fileIo.closeSync(file);
    } catch (e) {
      hilog.warn(0x30, 'CarAI', '%{public}s', 'launch mark failed');
    }
  }

  /** Index 页的 registerExceptionCallback 调用。返回可读的堆栈，供错误页显示 */
  static onKuiklyException(raw: string): string {
    let error: KotlinError = {};
    try {
      error = JSON.parse(raw) as KotlinError;
    } catch (e) {
      error = { name: 'KotlinException', message: '', stack: raw };
    }
    const name = error.name ?? 'KotlinException';
    const stack = error.stack ?? '';
    const text = `${name}: ${error.message ?? ''}\n${stack}`;
    CrashCatcher.print(text);
    CrashCatcher.write('kuikly', 'FATAL', name, error.message ?? '', stack, Date.now());
    CrashCatcher.importNow();
    return text;
  }

  /** 异常信息可能带用户数据，正式包不写进系统日志（崩溃记录里有脱敏后的完整内容） */
  private static print(text: string): void {
    if (!BuildProfile.DEBUG) {
      hilog.error(0x30, 'CarAI', '%{public}s', 'uncaught exception, see crash record');
      return;
    }
    // hilog 单行有长度限制，逐行打
    text.split('\n').forEach((line) => hilog.error(0x30, 'CarAI', '%{public}s', line));
  }

  private static importNow(): void {
    // 还没启动时不用管：共享层启动时会自己导入
    if (!AppHost.isStarted()) {
      return;
    }
    // 共享层自己启动失败时这里也会抛，不能再触发一次未捕获异常
    try {
      AppHost.call('crash.import');
    } catch (e) {
      hilog.warn(0x30, 'CarAI', '%{public}s', 'crash import deferred to next launch');
    }
  }

  private static watchSystemEvents(): void {
    try {
      hiAppEvent.addWatcher({
        name: 'carai_crash',
        appEventFilters: [{
          domain: hiAppEvent.domain.OS,
          names: [hiAppEvent.event.APP_CRASH, hiAppEvent.event.APP_FREEZE],
        }],
        onReceive: (domain: string, groups: Array<hiAppEvent.AppEventGroup>) => {
          groups.forEach((group) => {
            group.appEventInfos.forEach((info) => {
              CrashCatcher.onSystemEvent(group.name === hiAppEvent.event.APP_FREEZE, info.params as Record<string, Object>);
            });
          });
          CrashCatcher.importNow();
        },
      });
    } catch (e) {
      hilog.warn(0x30, 'CarAI', '%{public}s', 'hiAppEvent unavailable');
    }
  }

  private static onSystemEvent(freeze: boolean, params: Record<string, Object>): void {
    // JsError 已由 errorManager 当场记录
    if (!freeze && params['crash_type'] === 'JsError') {
      return;
    }
    const detail = (params['exception'] ?? {}) as Record<string, Object>;
    const time = Number(params['time'] ?? Date.now());
    const type = freeze ? 'AppFreeze' : 'NativeCrash';
    const message = String(detail['message'] ?? detail['name'] ?? '');
    const frames = (detail['frames'] ?? []) as Array<Record<string, Object>>;
    const stack = frames.length > 0
      ? frames.map((f) => `${f['file'] ?? ''} ${f['symbol'] ?? ''}+${f['offset'] ?? ''}`).join('\n')
      : JSON.stringify(detail);
    CrashCatcher.write('ohos', freeze ? 'ANR' : 'FATAL', type, message, stack, time);
  }

  private static write(source: string, kind: string, type: string, message: string, stack: string, time: number): void {
    try {
      if (!fileIo.accessSync(CrashCatcher.dir)) {
        fileIo.mkdirSync(CrashCatcher.dir);
      }
      const crash: CrashFile = {
        source: source, kind: kind, type: type, message: message, stack: stack.substring(0, MAX_STACK), time: time,
      };
      const path = `${CrashCatcher.dir}/${time}-${Math.floor(Math.random() * 1e9)}.json`;
      const file = fileIo.openSync(path, fileIo.OpenMode.CREATE | fileIo.OpenMode.WRITE_ONLY);
      fileIo.writeSync(file.fd, JSON.stringify(crash));
      fileIo.closeSync(file);
    } catch (e) {
      hilog.error(0x30, 'CarAI', '%{public}s', 'write crash file failed');
    }
  }
}
