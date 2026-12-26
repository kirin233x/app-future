import { KRAny, KuiklyRenderBaseModule, KuiklyRenderCallback } from '@kuikly-open/render';
import { window } from '@kit.ArkUI';
import { pasteboard, BusinessError } from '@kit.BasicServicesKit';
import { bundleManager, common, Want } from '@kit.AbilityKit';
import { call } from '@kit.TelephonyKit';
import { systemShare } from '@kit.ShareKit';
import { uniformTypeDescriptor } from '@kit.ArkData';
import { vibrator } from '@kit.SensorServiceKit';
import { webview } from '@kit.ArkWeb';
import { hilog } from '@kit.PerformanceAnalysisKit';
import { NavCommand, PageStack } from '../PageStack';
import { AppGlobal } from '../AppGlobal';
import { SystemObserver, SystemState } from '../SystemObserver';
import { fail, ModuleSupport } from './ModuleSupport';

interface SystemArgs {
  id?: string;
  darkContent?: boolean;
  text?: string;
  level?: string;
  tag?: string;
  message?: string;
  phone?: string;
  url?: string;
  title?: string;
  type?: string;
  on?: boolean;
  value?: number;
  orientation?: string;
}

interface OkResult {
  ok: boolean;
}

interface CanOpenResult {
  ok: boolean;
  can: boolean;
}

interface OpenedResult {
  ok: boolean;
  opened: boolean;
}

interface NetworkResult {
  ok: boolean;
  type: string;
}

/**
 * 系统能力 Module（异步，UI 线程）。协议见 docs/modules/bridge.md，共享层实现在 shared-core 的 bridge/ChannelServices.kt。
 * navigate 是全部页面跳转的唯一落点（PageStack）。
 * observe 多次回调（事件名固定 progress）；canOpenUrl / openUrl / networkType 单次回调；dial / share / vibrate 只发不收。
 */
export class KRSystemModule extends KuiklyRenderBaseModule {
  static readonly MODULE_NAME = 'KRSystemModule';

  syncMode(): boolean {
    return false;
  }

  call(method: string, params: KRAny, callback: KuiklyRenderCallback | null): KRAny {
    const a = ModuleSupport.parse<SystemArgs>(params);
    switch (method) {
      case 'setStatusBarStyle':
        this.setStatusBar(a.darkContent !== false);
        break;
      case 'openAppSettings':
        AppGlobal.openAppSettings();
        break;
      case 'copyToClipboard':
        pasteboard.getSystemPasteboard().setData(pasteboard.createData(pasteboard.MIMETYPE_TEXT_PLAIN, a.text ?? ''))
          .catch(() => {});
        break;
      case 'navigate':
        PageStack.navigate(ModuleSupport.parse<NavCommand>(params));
        break;
      case 'log':
        this.log(a.level ?? 'info', a.tag ?? 'CarAI', a.message ?? '');
        break;
      case 'dial':
        call.makeCall(a.phone ?? '').catch(() => {});
        break;
      case 'share':
        this.share(a.text ?? '', a.url ?? '', a.title ?? '');
        break;
      case 'setKeepScreenOn':
        this.withWindow((w) => w.setWindowKeepScreenOn(a.on === true));
        break;
      case 'setSecureScreen':
        this.withWindow((w) => w.setWindowPrivacyMode(a.on === true));
        break;
      case 'setBrightness':
        // -1 = 跟随系统
        this.withWindow((w) => w.setWindowBrightness(a.value ?? -1));
        break;
      case 'setOrientation':
        this.withWindow((w) => w.setPreferredOrientation(KRSystemModule.orientation(a.orientation ?? 'auto')));
        break;
      case 'vibrate':
        this.vibrate(a.type ?? 'light');
        break;
      case 'canOpenUrl': {
        const r: CanOpenResult = { ok: true, can: KRSystemModule.canOpen(a.url ?? '') };
        ModuleSupport.reply(callback, r);
        break;
      }
      case 'openUrl':
        this.openUrl(a.url ?? '', callback);
        break;
      case 'networkType': {
        const r: NetworkResult = { ok: true, type: SystemObserver.networkType() };
        ModuleSupport.reply(callback, r);
        break;
      }
      case 'setShortcuts':
        // 鸿蒙的快捷方式只能写在 resources/base/profile/shortcuts_config.json
        ModuleSupport.reply(callback, fail('unsupported', '鸿蒙的快捷方式在工程里配置'));
        break;
      case 'initSdk':
        ModuleSupport.reply(callback, KRSystemModule.initSdk(a.id ?? ''));
        break;
      case 'canPinShortcut': {
        const r: CanOpenResult = { ok: true, can: false };
        ModuleSupport.reply(callback, r);
        break;
      }
      case 'pinShortcut':
        ModuleSupport.reply(callback, fail('unsupported', '鸿蒙不支持把快捷方式放到桌面'));
        break;
      case 'observe':
        SystemObserver.start((state: SystemState) => ModuleSupport.reply(callback, state));
        break;
      case 'cancelObserve':
        SystemObserver.stop();
        break;
      default:
        break;
    }
    return null;
  }

  /** 由启动任务决定什么时候初始化，这里只写怎么初始化（docs/modules/startup.md） */
  private static initSdk(id: string): Object {
    if (id !== 'web_engine') {
      return fail('unsupported', `没有接入 ${id}`);
    }
    try {
      webview.WebviewController.initializeWebEngine();
      const r: OkResult = { ok: true };
      return r;
    } catch (e) {
      return fail('failed', JSON.stringify(e));
    }
  }

  /** scheme 需要在 module.json5 的 querySchemes 声明；http(s) 恒可打开 */
  private static canOpen(url: string): boolean {
    if (url.length === 0) {
      return false;
    }
    if (url.startsWith('http://') || url.startsWith('https://')) {
      return true;
    }
    try {
      return bundleManager.canOpenLink(url);
    } catch (e) {
      return false;
    }
  }

  private withWindow(action: (w: window.Window) => Promise<void>): void {
    const ctx = AppGlobal.context;
    if (!ctx) {
      return;
    }
    window.getLastWindow(ctx).then((w: window.Window) => action(w)).catch((e: BusinessError) => {
      hilog.warn(0x30, 'CarAI', 'window setting failed %{public}d', e.code);
    });
  }

  private static orientation(id: string): window.Orientation {
    switch (id) {
      case 'landscape':
        return window.Orientation.AUTO_ROTATION_LANDSCAPE;
      case 'portrait':
        return window.Orientation.PORTRAIT;
      default:
        // 与 EntryAbility 的默认策略一致
        return window.Orientation.FOLLOW_DESKTOP;
    }
  }

  private openUrl(url: string, callback: KuiklyRenderCallback | null): void {
    const ctx = AppGlobal.context;
    if (!ctx || url.length === 0) {
      const r: OpenedResult = { ok: true, opened: false };
      ModuleSupport.reply(callback, r);
      return;
    }
    const done = (opened: boolean): void => {
      const r: OpenedResult = { ok: true, opened: opened };
      ModuleSupport.reply(callback, r);
    };
    if (url.startsWith('http://') || url.startsWith('https://')) {
      // 网页：交给系统浏览器
      const want: Want = { action: 'ohos.want.action.viewData', entities: ['entity.system.browsable'], uri: url };
      ctx.startAbility(want).then(() => done(true)).catch(() => done(false));
      return;
    }
    ctx.openLink(url, { appLinkingOnly: false }).then(() => done(true)).catch((e: BusinessError) => {
      hilog.warn(0x30, 'CarAI', 'openLink failed %{public}d', e.code);
      done(false);
    });
  }

  private share(text: string, url: string, title: string): void {
    const ctx = AppGlobal.context;
    if (!ctx) {
      return;
    }
    const content = url.length > 0 ? `${text}\n${url}` : text;
    const record: systemShare.SharedRecord = {
      utd: uniformTypeDescriptor.UniformDataType.PLAIN_TEXT,
      content: content,
      title: title.length > 0 ? title : undefined,
    };
    const data = new systemShare.SharedData(record);
    new systemShare.ShareController(data).show(ctx as common.UIAbilityContext, {
      previewMode: systemShare.SharePreviewMode.DEFAULT,
      selectionMode: systemShare.SelectionMode.SINGLE,
    }).catch(() => {});
  }

  private vibrate(type: string): void {
    let duration = 20;
    switch (type) {
      case 'selection':
        duration = 10;
        break;
      case 'medium':
        duration = 35;
        break;
      case 'heavy':
      case 'success':
        duration = 60;
        break;
      case 'warning':
      case 'error':
        duration = 120;
        break;
      default:
        break;
    }
    const effect: vibrator.VibrateTime = { type: 'time', duration: duration };
    const attr: vibrator.VibrateAttribute = { id: 0, usage: 'touch' };
    vibrator.startVibration(effect, attr).catch(() => {});
  }

  private log(level: string, tag: string, message: string): void {
    const fmt = '[%{public}s] %{public}s';
    switch (level) {
      case 'debug':
      case 'verbose':
        hilog.debug(0x30, 'CarAI', fmt, tag, message);
        break;
      case 'warn':
        hilog.warn(0x30, 'CarAI', fmt, tag, message);
        break;
      case 'error':
        hilog.error(0x30, 'CarAI', fmt, tag, message);
        break;
      default:
        hilog.info(0x30, 'CarAI', fmt, tag, message);
        break;
    }
  }

  private setStatusBar(darkContent: boolean): void {
    const ctx = AppGlobal.context;
    if (!ctx) {
      return;
    }
    window.getLastWindow(ctx).then((win: window.Window) => {
      const props: window.SystemBarProperties = {
        statusBarContentColor: darkContent ? '#FF000000' : '#FFFFFFFF',
        navigationBarContentColor: darkContent ? '#FF000000' : '#FFFFFFFF',
      };
      win.setWindowSystemBarProperties(props).catch(() => {});
    }).catch(() => {});
  }
}
