import { i18n } from '@kit.LocalizationKit';
import { pasteboard } from '@kit.BasicServicesKit';
import BuildProfile from 'BuildProfile';

/**
 * 页面崩溃后盖在 Kuikly 容器上的 ArkUI 页面，与 Android 的 ErrorPage.kt 对应。
 * 正式包：说明 + 重试；调试包多显示可滚动、可复制的堆栈，并能关掉。
 */
@Component
export struct ErrorPage {
  stack: string = '';
  onRetry: () => void = () => {};
  onDismiss: () => void = () => {};
  private zh: boolean = i18n.System.getSystemLanguage().startsWith('zh');

  private tr(zhText: string, enText: string): string {
    return this.zh ? zhText : enText;
  }

  build() {
    Column({ space: 12 }) {
      Text(this.tr('页面出错了', 'This page stopped working'))
        .fontSize(18)
        .fontWeight(FontWeight.Bold)
        .fontColor($r('sys.color.font_primary'))
      Text(this.tr('问题已记录。你可以重试，或返回上一页。', "We've logged the problem. Try again, or go back."))
        .fontSize(14)
        .fontColor($r('sys.color.font_secondary'))
        .textAlign(TextAlign.Center)
      if (BuildProfile.DEBUG) {
        Scroll() {
          Text(this.stack)
            .fontSize(11)
            .fontFamily('monospace')
            .fontColor($r('sys.color.font_primary'))
            .copyOption(CopyOptions.InApp)
            .padding(12)
        }
        .layoutWeight(1)
        .width('100%')
        .align(Alignment.TopStart)
        .backgroundColor($r('sys.color.comp_background_secondary'))
        .borderRadius(12)
      }
      Button(this.tr('重试', 'Try again')).width('100%').height(46).onClick(() => this.onRetry())
      if (BuildProfile.DEBUG) {
        Button(this.tr('复制堆栈', 'Copy stack trace')).width('100%').height(46).buttonStyle(ButtonStyleMode.NORMAL)
          .onClick(() => {
            pasteboard.getSystemPasteboard().setData(pasteboard.createData(pasteboard.MIMETYPE_TEXT_PLAIN, this.stack))
              .catch(() => {});
          })
        Button(this.tr('关闭', 'Dismiss')).width('100%').height(46).buttonStyle(ButtonStyleMode.NORMAL)
          .onClick(() => this.onDismiss())
      }
    }
    .width('100%')
    .height('100%')
    .justifyContent(FlexAlign.Center)
    .padding({ left: 24, right: 24, top: 64, bottom: 32 })
    .backgroundColor($r('sys.color.background_primary'))
  }
}
