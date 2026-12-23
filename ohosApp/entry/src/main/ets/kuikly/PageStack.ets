import { display, Router, router, UIContext, uiObserver } from '@kit.ArkUI';
import { common } from '@kit.AbilityKit';
import { util } from '@kit.ArkTS';
import { BusinessError } from '@kit.BasicServicesKit';
import { hilog } from '@kit.PerformanceAnalysisKit';
import { AppGlobal } from './AppGlobal';
import { AppHost } from './host/AppHost';

/** 共享层发来的导航指令（协议见 docs/modules/bridge.md 的 navigate） */
export interface NavCommand {
  op?: string;
  seq?: number;
  id?: string;
  page?: string;
  params?: Record<string, Object>;
  transition?: string;
  delta?: number;
  from?: string;
  target?: string;
}

/** 页面的 router 参数：栈信息跟着页面走，不另存一份 */
export interface RouteParams {
  routeId: string;
  page: string;
  transition: string;
  data: Record<string, Object>;
}

interface RouteEntry {
  id: string;
  page: string;
}

interface SyncArgs {
  ack: number;
  entries: RouteEntry[];
}

interface OpenUrlArgs {
  url: string;
  source: string;
}

/** 页面 pageTransition() 读取的转场参数：新页面从 (x, y, opacity) 进入，下面一页移动到 underX */
export interface PageMotion {
  duration: number;
  x: number;
  y: number;
  opacity: number;
  underX: number;
}

const HOME = 'home';
/** 与 Android integers.xml、iOS KRPageStack 一致 */
const DURATION = 300;

/**
 * 鸿蒙页面栈：执行共享层的导航指令，规则与 core 的 RouteStack.reduce 一致。
 * 栈就是系统 router 的页面栈（getStateByIndex），退多页用一次 back(index)，中间页不闪过；
 * 系统返回由 uiObserver 感知，每次变化后经 `router.sync` 回报。router 的操作是异步的，指令逐条排队执行。
 *
 * 新增原生页面：在 resources/base/profile/main_pages.json 登记，再在 urlOf 里加分支。
 */
export class PageStack {
  /** 当前栈顶页面的转场：打开前设好，返回时（含系统手势）播放它的反向 */
  static motion: PageMotion = { duration: DURATION, x: 0, y: 0, opacity: 1, underX: 0 };
  private static ui: UIContext | null = null;
  private static rootId: string = '';
  private static ack: number = 0;
  private static queue: NavCommand[] = [];
  private static busy: boolean = false;

  /** 主页加载完成后调用（EntryAbility） */
  static attach(ui: UIContext, context: common.UIAbilityContext): void {
    PageStack.ui = ui;
    PageStack.rootId = util.generateRandomUUID();
    PageStack.busy = false;
    uiObserver.on('routerPageUpdate', context, PageStack.onPageUpdate);
    PageStack.sync(PageStack.entries());
    PageStack.drain();
  }

  /** 窗口销毁而进程还在：栈已经没了，告诉共享层，避免下次启动按旧栈跳转 */
  static detach(context: common.UIAbilityContext): void {
    uiObserver.off('routerPageUpdate', context, PageStack.onPageUpdate);
    PageStack.ui = null;
    PageStack.queue = [];
    PageStack.sync([]);
  }

  static navigate(command: NavCommand): void {
    PageStack.queue.push(command);
    PageStack.drain();
  }

  /** 外部链接入口（scheme、App Linking、推送、扫码）。source：link / push / h5 / scan，写进埋点 */
  static openLink(url: string, source: string): void {
    const args: OpenUrlArgs = { url: url, source: source };
    AppHost.call('router.openUrl', args);
  }

  // ---------------------------------------------------------------- 指令

  private static async drain(): Promise<void> {
    if (PageStack.busy) {
      return;
    }
    PageStack.busy = true;
    while (PageStack.ui && PageStack.queue.length > 0) {
      const ui: UIContext = PageStack.ui;
      const command = PageStack.queue.shift() as NavCommand;
      try {
        await PageStack.execute(ui.getRouter(), command);
      } catch (e) {
        // 100003：系统页面栈最多 32 层
        const err = e as BusinessError;
        hilog.error(0x30, 'CarAI', 'navigate %{public}s failed: %{public}d %{public}s', command.op ?? '', err.code ?? -1, err.message ?? '');
      }
      if (command.seq !== undefined) {
        PageStack.ack = command.seq;
      }
      // 单独保护：这里抛异常会让 busy 一直为 true，之后再也跳转不了
      try {
        if (PageStack.ui) {
          PageStack.applyMotion(PageStack.topTransition());
          PageStack.sync(PageStack.entries());
        }
      } catch (e) {
        hilog.error(0x30, 'CarAI', '%{public}s', 'sync page stack failed');
      }
    }
    PageStack.busy = false;
  }

  private static async execute(r: Router, c: NavCommand): Promise<void> {
    const entries = PageStack.entries();
    const page = c.page ?? '';
    switch (c.op) {
      case 'push':
      case 'replace': {
        const replace = c.op === 'replace';
        if (page === 'native/app_settings') {
          // 系统设置不属于本 App 的页面栈
          AppGlobal.openAppSettings();
          if (replace) {
            await PageStack.popTo(r, entries.length - 2);
          }
          return;
        }
        await PageStack.open(r, c, replace);
        return;
      }
      case 'back':
        if (c.from !== undefined && !entries.some((e) => e.id === c.from)) {
          return; // 发起页已经关闭
        }
        await PageStack.popTo(r, Math.max(0, entries.length - 1 - (c.delta ?? 1)));
        return;
      case 'backTo':
        await PageStack.popTo(r, entries.findIndex((e) => e.id === c.target));
        return;
      case 'main': {
        const i = entries.findIndex((e) => e.page === page);
        if (i >= 0) {
          await PageStack.popTo(r, i);
          return;
        }
        await PageStack.open(r, c, true);
        r.clear();
        await PageStack.waitLength(r, 1);
        return;
      }
      default:
        return;
    }
  }

  private static async open(r: Router, c: NavCommand, replace: boolean): Promise<void> {
    const params: RouteParams = {
      routeId: c.id ?? util.generateRandomUUID(),
      page: c.page ?? '',
      transition: c.transition ?? (c.op === 'main' ? 'fade' : 'slide'),
      data: c.params ?? {},
    };
    PageStack.applyMotion(params.transition);
    const options: router.RouterOptions = { url: PageStack.urlOf(params.page), params: params };
    if (replace) {
      await r.replaceUrl(options);
    } else {
      await r.pushUrl(options);
    }
  }

  private static urlOf(page: string): string {
    return page.startsWith('native/') ? 'pages/NativeDemo' : 'pages/Index';
  }

  /** index 从 0 起；系统的页面下标从 1 起 */
  private static async popTo(r: Router, index: number): Promise<void> {
    if (index < 0 || index >= Number(r.getLength()) - 1) {
      return;
    }
    r.back(index + 1);
    await PageStack.waitLength(r, index + 1);
  }

  /** back / clear 没有完成回调：等栈深到位再执行下一条，最多等 1 秒 */
  private static async waitLength(r: Router, length: number): Promise<void> {
    for (let i = 0; i < 60 && Number(r.getLength()) !== length; i++) {
      await new Promise<void>((resolve) => {
        setTimeout(() => resolve(), 16);
      });
    }
  }

  // ---------------------------------------------------------------- 栈信息

  private static paramsAt(index: number): RouteParams | null {
    const state = PageStack.ui?.getRouter().getStateByIndex(index + 1);
    const p = state?.params as RouteParams | undefined;
    return p?.routeId ? p : null;
  }

  private static depth(): number {
    return PageStack.ui ? Number(PageStack.ui.getRouter().getLength()) : 0;
  }

  /** 启动页没有 router 参数，它就是主页 */
  private static entries(): RouteEntry[] {
    const list: RouteEntry[] = [];
    for (let i = 0; i < PageStack.depth(); i++) {
      const p = PageStack.paramsAt(i);
      const e: RouteEntry = { id: p?.routeId ?? PageStack.rootId, page: p?.page ?? HOME };
      list.push(e);
    }
    return list;
  }

  private static topTransition(): string {
    return PageStack.paramsAt(PageStack.depth() - 1)?.transition ?? 'fade';
  }

  private static sync(entries: RouteEntry[]): void {
    const args: SyncArgs = { ack: PageStack.ack, entries: entries };
    AppHost.call('router.sync', args);
  }

  /** 系统返回键 / 手势：等系统改完栈再读。指令执行中不用管，执行完会统一回报 */
  private static onPageUpdate = (info: uiObserver.RouterPageInfo): void => {
    if (info.state !== uiObserver.RouterPageState.ON_PAGE_SHOW && info.state !== uiObserver.RouterPageState.ABOUT_TO_DISAPPEAR) {
      return;
    }
    setTimeout(() => {
      if (PageStack.ui && !PageStack.busy) {
        PageStack.applyMotion(PageStack.topTransition());
        PageStack.sync(PageStack.entries());
      }
    }, 0);
  };

  // ---------------------------------------------------------------- 转场

  private static applyMotion(transition: string): void {
    const d = display.getDefaultDisplaySync();
    const width = d.width / d.densityPixels;
    const height = d.height / d.densityPixels;
    const m: PageMotion = { duration: DURATION, x: 0, y: 0, opacity: 1, underX: 0 };
    switch (transition) {
      case 'none':
        m.duration = 0;
        break;
      case 'bottom':
        m.y = height;
        break;
      case 'fade':
        m.opacity = 0;
        break;
      default:
        m.x = width;
        m.underX = -width * 0.3;
        break;
    }
    PageStack.motion = m;
  }
}
