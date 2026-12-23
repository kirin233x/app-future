import { display } from '@kit.ArkUI';
import { KRNativeRenderController, KRRecord } from '@kuikly-open/render';

const EVENT = 'caraiFoldChanged';

/**
 * 折叠屏折痕上报。Kuikly 已提供铰链状态与窗口尺寸，这里只补折痕位置（页面里读 LocalWindowInfo）。
 * 每个 Kuikly 页面一个实例。对应共享层 uikit 的 HostFold。
 */
export class FoldObserver {
  private controller: KRNativeRenderController | null = null;
  private readonly listener = (): void => { this.send(); };

  start(controller: KRNativeRenderController): void {
    this.stop();
    this.controller = controller;
    try {
      if (!display.isFoldable()) {
        return;
      }
      display.on('foldStatusChange', this.listener);
      // 旋转后折痕坐标会变
      display.on('change', this.listener);
      this.send();
    } catch (e) {
      // 折叠能力不可用时当普通手机
    }
  }

  stop(): void {
    if (!this.controller) {
      return;
    }
    this.controller = null;
    try {
      display.off('foldStatusChange', this.listener);
      display.off('change', this.listener);
    } catch (e) {
      // 没有注册过
    }
  }

  /** 页面首帧之前发的事件会丢，首帧后再补一次 */
  send(): void {
    try {
      if (!this.controller || !display.isFoldable()) {
        return;
      }
      const rect = display.getCurrentFoldCreaseRegion()?.creaseRects?.[0];
      const data: KRRecord = {
        'state': FoldObserver.stateOf(display.getFoldStatus()),
        'x': px2vp(rect?.left ?? 0),
        'y': px2vp(rect?.top ?? 0),
        'width': px2vp(rect?.width ?? 0),
        'height': px2vp(rect?.height ?? 0),
      };
      this.controller.sendEvent(EVENT, data);
    } catch (e) {
      // 同上
    }
  }

  private static stateOf(status: display.FoldStatus): string {
    switch (status) {
      case display.FoldStatus.FOLD_STATUS_FOLDED:
        return 'closed';
      case display.FoldStatus.FOLD_STATUS_HALF_FOLDED:
        return 'half';
      case display.FoldStatus.FOLD_STATUS_EXPANDED:
        return 'open';
      default:
        return 'none';
    }
  }
}
