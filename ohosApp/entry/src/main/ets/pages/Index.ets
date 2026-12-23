import { KRNativeRenderController, KRRecord, KRRenderNativeMode, Kuikly } from '@kuikly-open/render';
import router from '@ohos.router';
import globalNativeManager from '../kuikly/MyNativeManager';
import { KuiklyViewDelegate } from '../kuikly/KuiklyViewDelegate';
import { withGlobalConfig } from '../kuikly/AppPageData';
import { PageStack, RouteParams } from '../kuikly/PageStack';
import { CrashCatcher } from '../kuikly/CrashCatcher';
import { FoldObserver } from '../kuikly/FoldObserver';
import { PageErrorGuard } from '../kuikly/PageErrorGuard';
import { ErrorPage } from '../components/ErrorPage';

@Entry
@Component
struct Index {
  private kuiklyViewDelegate = new KuiklyViewDelegate();
  private kuiklyController: KRNativeRenderController | null = null;
  private foldObserver = new FoldObserver();
  private pageName: string = 'home';
  private pageData: KRRecord = {};
  @State private errorStack: string = '';
  @State private mounted: boolean = true;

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

  aboutToDisappear(): void {
    this.foldObserver.stop();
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

  /** 卸载坏掉的页面再重新创建；delegate 就是渲染控制器，不能复用 */
  private retry(): void {
    this.errorStack = '';
    this.mounted = false;
    setTimeout(() => {
      this.kuiklyViewDelegate = new KuiklyViewDelegate();
      this.mounted = true;
      // 页面一直可见，系统不会再触发 onPageShow，要自己告诉新的 delegate
      setTimeout(() => { this.kuiklyViewDelegate.pageDidAppear(); }, 0);
    }, 50); // 隔几帧，保证旧组件已经销毁
  }

  build() {
    Stack() {
      if (this.mounted) {
        Kuikly({
          pageName: this.pageName,
          pageData: this.pageData,
          delegate: this.kuiklyViewDelegate,
          contextCode: '',
          executeMode: KRRenderNativeMode.Native,
          nativeManager: globalNativeManager,
          onControllerReadyCallback: (controller) => {
            this.kuiklyController = controller;
            const guard = new PageErrorGuard();
            this.foldObserver.start(controller);
            guard.onLoaded = () => this.foldObserver.send();
            controller.addKuiklyRenderViewLifecycleCallback(guard);
            controller.registerExceptionCallback((executeMode, stack) => {
              const text = CrashCatcher.onKuiklyException(stack);
              if (guard.shouldShow()) {
                this.errorStack = text;
              }
            });
          },
        })
      }
      if (this.errorStack.length > 0) {
        ErrorPage({ stack: this.errorStack, onRetry: () => this.retry(), onDismiss: () => { this.errorStack = ''; } })
      }
    }
    .width('100%')
    .height('100%')
    .expandSafeArea([SafeAreaType.KEYBOARD]);
  }
}
