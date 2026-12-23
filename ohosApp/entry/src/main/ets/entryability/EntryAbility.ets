import { AbilityConstant, UIAbility, Want } from '@kit.AbilityKit';
import { hilog } from '@kit.PerformanceAnalysisKit';
import { window } from '@kit.ArkUI';
import { KuiklyRenderAdapterManager } from '@kuikly-open/render';
import { AppKRRouterAdapter } from '../kuikly/AppKRRouterAdapter';
import { AppKRLogAdapter } from '../kuikly/AppKRLogAdapter';
import { AppKRVideoAdapter } from '../kuikly/views/AppKRVideoAdapter';
import { MMKV } from '@tencent/mmkv';
import { AppGlobal } from '../kuikly/AppGlobal';
import { AppHost } from '../kuikly/host/AppHost';

export default class EntryAbility extends UIAbility {
  onCreate(want: Want, launchParam: AbilityConstant.LaunchParam): void {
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
  }

  onWindowStageCreate(windowStage: window.WindowStage): void {
    windowStage.loadContent('pages/Index', (err) => {
      if (err.code) {
        hilog.error(0x30, 'CarAI', 'loadContent failed: %{public}s', JSON.stringify(err));
      }
    });
    // 全屏布局，安全区由 Kuikly 页面自己处理（与 Android/iOS 一致）
    windowStage.getMainWindowSync().setWindowLayoutFullScreen(true);
  }
}
