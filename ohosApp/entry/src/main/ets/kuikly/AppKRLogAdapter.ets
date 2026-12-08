import { IKRLogAdapter } from '@kuikly-open/render';
import { hilog } from '@kit.PerformanceAnalysisKit';

// Kotlin 侧 KLog 输出到 hilog（DevEco Log 窗口按 tag 过滤）
export class AppKRLogAdapter implements IKRLogAdapter {
  i(tag: string, msg: string): void {
    hilog.info(0x30, tag, '%{public}s', msg);
  }

  d(tag: string, msg: string): void {
    hilog.debug(0x30, tag, '%{public}s', msg);
  }

  e(tag: string, msg: string): void {
    hilog.error(0x30, tag, '%{public}s', msg);
  }
}
