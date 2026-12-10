import { AbilityConstant, UIAbility, Want } from '@kit.AbilityKit';
import { hilog } from '@kit.PerformanceAnalysisKit';
import { window } from '@kit.ArkUI';
import { KuiklyRenderAdapterManager } from '@kuikly-open/render';
import { AppKRRouterAdapter } from '../kuikly/AppKRRouterAdapter';
import { AppKRLogAdapter } from '../kuikly/AppKRLogAdapter';
import { MMKV } from '@tencent/mmkv';

export default class EntryAbility extends UIAbility {
  onCreate(want: Want, launchParam: AbilityConstant.LaunchParam): void {
    // 原生 SDK 初始化放这里（MMKV 必须在任何 Kuikly 页面之前初始化）
    MMKV.initialize(this.context.getApplicationContext());
    // Kuikly 适配器：日志、路由
    KuiklyRenderAdapterManager.krLogAdapter = new AppKRLogAdapter();
    KuiklyRenderAdapterManager.krRouterAdapter = new AppKRRouterAdapter();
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
