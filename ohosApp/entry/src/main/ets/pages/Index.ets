import { KRNativeRenderController, KRRecord, KRRenderNativeMode, Kuikly } from '@kuikly-open/render';
import router from '@ohos.router';
import { hilog } from '@kit.PerformanceAnalysisKit';
import globalNativeManager from '../kuikly/MyNativeManager';
import { KuiklyViewDelegate } from '../kuikly/KuiklyViewDelegate';
import { withGlobalConfig } from '../kuikly/AppPageData';
import { PageStack, RouteParams } from '../kuikly/PageStack';

@Entry
@Component
struct Index {
  private kuiklyViewDelegate = new KuiklyViewDelegate();
  private kuiklyController: KRNativeRenderController | null = null;
  private pageName: string = 'home';
  private pageData: KRRecord = {};

  aboutToAppear(): void {
    const params = router.getParams() as RouteParams | undefined;
    let raw: KRRecord | null = null;
    if (params?.page) {
      // 由 PageStack 打开的页面
      this.pageName = params.page;
      raw = params.data as KRRecord;
    }
    // 启动页为 "home"（shared-ui-kuikly 的 Pages.HOME）；每个页面都带上全局配置
    this.pageData = withGlobalConfig(getContext(this), raw);
  }

  onPageShow(): void {
    this.kuiklyViewDelegate.pageDidAppear();
  }

  onPageHide(): void {
    this.kuiklyViewDelegate.pageDidDisappear();
  }

  onBackPress(): boolean | void {
    return this.kuiklyController?.onBackPress();
  }

  /** 转场由 PageStack 按当前栈顶页面决定（右滑 / 底部弹出 / 淡入 / 无），系统每次播放前重新读取 */
  pageTransition() {
    PageTransitionEnter({ type: RouteType.Push, duration: PageStack.motion.duration, curve: Curve.FastOutSlowIn })
      .translate({ x: PageStack.motion.x, y: PageStack.motion.y })
      .opacity(PageStack.motion.opacity)
    PageTransitionExit({ type: RouteType.Push, duration: PageStack.motion.duration, curve: Curve.FastOutSlowIn })
      .translate({ x: PageStack.motion.underX })
    PageTransitionEnter({ type: RouteType.Pop, duration: PageStack.motion.duration, curve: Curve.FastOutSlowIn })
      .translate({ x: PageStack.motion.underX })
    PageTransitionExit({ type: RouteType.Pop, duration: PageStack.motion.duration, curve: Curve.FastOutSlowIn })
      .translate({ x: PageStack.motion.x, y: PageStack.motion.y })
      .opacity(PageStack.motion.opacity)
  }

  build() {
    Stack() {
      Kuikly({
        pageName: this.pageName,
        pageData: this.pageData,
        delegate: this.kuiklyViewDelegate,
        contextCode: '',
        executeMode: KRRenderNativeMode.Native,
        nativeManager: globalNativeManager,
        onControllerReadyCallback: (controller) => {
          this.kuiklyController = controller;
          controller.registerExceptionCallback((executeMode, stack) => {
            // Kotlin 未捕获异常：逐行打到 hilog（tag: CarAI），并弹窗显示，避免只看到白屏
            stack.split('\n').forEach((line) => hilog.error(0x30, 'CarAI', '%{public}s', line));
            AlertDialog.show({ title: 'Kotlin 异常', message: stack, autoCancel: true });
          });
        },
      })
    }
    .width('100%')
    .height('100%')
    .expandSafeArea([SafeAreaType.KEYBOARD]);
  }
}
