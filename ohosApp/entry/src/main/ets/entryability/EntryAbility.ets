import { AbilityConstant, Configuration, UIAbility, Want } from '@kit.AbilityKit';
import { hilog } from '@kit.PerformanceAnalysisKit';
import { window } from '@kit.ArkUI';
import { KuiklyRenderAdapterManager } from '@kuikly-open/render';
import { AppKRRouterAdapter } from '../kuikly/AppKRRouterAdapter';
import { AppKRLogAdapter } from '../kuikly/AppKRLogAdapter';
import { AppKRVideoAdapter } from '../kuikly/views/AppKRVideoAdapter';
import { MMKV } from '@tencent/mmkv';
import { AppGlobal } from '../kuikly/AppGlobal';
import { AppHost } from '../kuikly/host/AppHost';
import { PageStack } from '../kuikly/PageStack';
import { CrashCatcher } from '../kuikly/CrashCatcher';
import { SystemObserver } from '../kuikly/SystemObserver';

export default class EntryAbility extends UIAbility {
  onCreate(want: Want, launchParam: AbilityConstant.LaunchParam): void {
    // 最先安装：后面任何一步初始化崩溃都要有记录
    CrashCatcher.install(this.context.filesDir);
    // 原生 SDK 初始化放这里（MMKV 必须在任何 Kuikly 页面之前初始化）
    MMKV.initialize(this.context.getApplicationContext());
    // 原生 Module 用到的进程级上下文（沙盒路径、拉起设置页等）
    AppGlobal.init(this.context);
    // 埋点：接入统计 SDK 时在这里替换 KRTrackerModule.adapter
    // Kuikly 适配器：日志、路由、视频
    KuiklyRenderAdapterManager.krLogAdapter = new AppKRLogAdapter();
    KuiklyRenderAdapterManager.krRouterAdapter = new AppKRRouterAdapter();
    KuiklyRenderAdapterManager.krVideoViewAdapter = new AppKRVideoAdapter();
    // 共享层运行时（登录态 / 环境 / 主题 / 埋点）：ArkUI 原生页面与 Kuikly 页面共用一份。放在 MMKV、适配器之后
    AppHost.start(this.context);
    AppHost.launch('normal');
    // 冷启动带着链接进来：共享层等主页入栈后再打开目标页
    this.openLink(want);
  }

  /** App 已在运行时被链接拉起（系统会先把 App 切到前台） */
  onNewWant(want: Want, launchParam: AbilityConstant.LaunchParam): void {
    this.openLink(want);
  }

  /** carai:// 与 App Linking 的 https 链接都在 want.uri；普通点图标启动时为空 */
  private openLink(want: Want): void {
    if (want.uri) {
      // 通知点击：本地通知带 source，Push Kit 的点击消息带 _push_msgid
      const push = want.parameters?.['source'] === 'push' || want.parameters?.['_push_msgid'] !== undefined;
      PageStack.openLink(want.uri, push ? 'push' : 'link');
      return;
    }
    // 长按桌面图标的菜单（shortcuts_config.json）直接带 link；桌面小组件带的是 params，一段 JSON
    const link = want.parameters?.['link'] ?? EntryAbility.widgetLink(want);
    if (typeof link === 'string' && link.length > 0) {
      PageStack.openLink(link, 'link');
    }
  }

  private static widgetLink(want: Want): string {
    try {
      return (JSON.parse(want.parameters?.['params'] as string) as Record<string, string>)['link'] ?? '';
    } catch (e) {
      return '';
    }
  }

  onConfigurationUpdate(newConfig: Configuration): void {
    SystemObserver.onConfiguration(newConfig);
  }

  onMemoryLevel(level: AbilityConstant.MemoryLevel): void {
    SystemObserver.onMemoryLevel(level);
  }

  onWindowStageCreate(windowStage: window.WindowStage): void {
    windowStage.loadContent('pages/Index', (err) => {
      if (err.code) {
        hilog.error(0x30, 'CarAI', 'loadContent failed: %{public}s', JSON.stringify(err));
        return;
      }
      PageStack.attach(windowStage.getMainWindowSync().getUIContext(), this.context);
    });
    // 直板手机竖屏；折叠屏展开、平板跟随桌面的旋转策略
    windowStage.getMainWindowSync().setPreferredOrientation(window.Orientation.FOLLOW_DESKTOP);
    // 全屏布局，安全区由 Kuikly 页面自己处理（与 Android/iOS 一致）
    windowStage.getMainWindowSync().setWindowLayoutFullScreen(true);
  }

  onForeground(): void {
    SystemObserver.onForeground(true);
  }

  onBackground(): void {
    SystemObserver.onForeground(false);
  }

  onWindowStageDestroy(): void {
    PageStack.detach(this.context);
  }
}
