import router from '@ohos.router';

/** 原生页面示例：Kuikly 里 Router.openNative("demo") 打开（页面名 native/demo） */
@Entry
@Component
struct NativeDemo {
  @State name: string = '';
  @State params: string = '';

  aboutToAppear(): void {
    const p = router.getParams() as Record<string, string> | undefined;
    this.name = p?.name ?? '';
    this.params = p?.pageData ?? '';
  }

  build() {
    Column({ space: 20 }) {
      Text(`这是鸿蒙 ArkUI 原生页面\nnative/${this.name}\n参数：${this.params}`)
        .fontSize(16)
        .textAlign(TextAlign.Center)
      Button('返回').onClick(() => router.back())
    }
    .width('100%')
    .height('100%')
    .justifyContent(FlexAlign.Center)
  }
}
