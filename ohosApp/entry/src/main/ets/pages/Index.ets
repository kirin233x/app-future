import { KRNativeRenderController, KRRecord, KRRenderNativeMode, Kuikly } from '@kuikly-open/render';
import router from '@ohos.router';
import globalNativeManager from '../kuikly/MyNativeManager';
import { KuiklyViewDelegate } from '../kuikly/KuiklyViewDelegate';
import { withGlobalConfig } from '../kuikly/AppPageData';
import { CrashCatcher } from '../kuikly/CrashCatcher';
import { PageErrorGuard } from '../kuikly/PageErrorGuard';
import { ErrorPage } from '../components/ErrorPage';

@Entry
@Component
struct Index {
  private kuiklyViewDelegate = new KuiklyViewDelegate();
  private kuiklyController: KRNativeRenderController | null = null;
  private pageName: string = 'home';
  private pageData: KRRecord = {};
  @State private errorStack: string = '';
  @State private mounted: boolean = true;

  aboutToAppear(): void {
    const params = router.getParams() as Record<string, Object> | undefined;
    let raw: KRRecord | null = null;
    if (params?.pageName) {
      // 由 Kotlin 侧 Router.open 打开的页面
      this.pageName = params.pageName as string;
      raw = (params.pageData as KRRecord | null) ?? null;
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

  /** 卸载坏掉的页面再重新创建；delegate 就是渲染控制器，不能复用 */
  private retry(): void {
    this.errorStack = '';
    this.mounted = false;
    setTimeout(() => {
      this.kuiklyViewDelegate = new KuiklyViewDelegate();
      this.mounted = true;
    }, 0);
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
