import { KRNativeRenderController, KRRecord, KRRenderNativeMode, Kuikly } from '@kuikly-open/render';
import router from '@ohos.router';
import { hilog } from '@kit.PerformanceAnalysisKit';
import globalNativeManager from '../kuikly/MyNativeManager';
import { KuiklyViewDelegate } from '../kuikly/KuiklyViewDelegate';
import { loadLlmPageData } from '../kuikly/LlmConfig';

@Entry
@Component
struct Index {
  private kuiklyViewDelegate = new KuiklyViewDelegate();
  private kuiklyController: KRNativeRenderController | null = null;
  private pageName: string = 'genui';
  private pageData: KRRecord = {};

  aboutToAppear(): void {
    const params = router.getParams() as Record<string, Object> | undefined;
    if (params?.pageName) {
      // 由 Kotlin 侧 RouterModule.openPage 打开的页面
      this.pageName = params.pageName as string;
      this.pageData = (params.pageData as KRRecord | null) ?? {};
    } else {
      // 启动页：GenUI Demo，带上 LLM 配置
      this.pageData = loadLlmPageData(getContext(this));
    }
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
            // Kotlin 未捕获异常：逐行打到 hilog（tag: KuiklyDemo），并弹窗显示，避免只看到白屏
            stack.split('\n').forEach((line) => hilog.error(0x30, 'KuiklyDemo', '%{public}s', line));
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
