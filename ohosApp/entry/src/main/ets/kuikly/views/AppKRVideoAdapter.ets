import {
  IKRVideoViewAdapter,
  IKRVideoViewController,
  IKRVideoViewListener,
  KRValue,
  KRVideoPlayState,
  KRVideoView,
  KRVideoViewContentMode,
  KuiklyRenderBaseView,
  KuiklyRenderCallback
} from '@kuikly-open/render';
import { ComponentContent } from '@kit.ArkUI';
import { UIContext } from '@ohos.arkui.UIContext';

/** 会触发界面刷新的参数，挂载前后设置都有效 */
@Observed
class VideoModel {
  src: string = '';
  muted: boolean = false;
  rate: number = 1;
  fit: ImageFit = ImageFit.Contain;
}

/** 共享层 AppVideo 的鸿蒙落地：ArkUI Video 组件，自带 HLS。协议见 docs/modules/native-view.md */
class AppVideoController implements IKRVideoViewController {
  readonly model: VideoModel = new VideoModel();
  readonly player: VideoController = new VideoController();
  private listeners: Set<IKRVideoViewListener> = new Set();
  private prepared: boolean = false;
  private wantPlay: boolean = false;
  private pendingSeek: number = -1;
  private totalMs: number = 0;

  addListener(listener: IKRVideoViewListener): void {
    this.listeners.add(listener);
  }

  removeListener(listener: IKRVideoViewListener): void {
    this.listeners.delete(listener);
  }

  setSrc(src: string): void {
    this.model.src = src;
  }

  preplay(): void {
  }

  play(): void {
    this.wantPlay = true;
    // 组件准备好之前调用 start 会被丢弃，等 onPrepared 再播
    if (this.prepared) {
      this.player.start();
    }
  }

  pause(): void {
    this.wantPlay = false;
    if (this.prepared) {
      this.player.pause();
    }
  }

  stop(): void {
    this.wantPlay = false;
    if (this.prepared) {
      this.player.stop();
    }
  }

  setVideoContentMode(mode: KRVideoViewContentMode): void {
    if (mode === KRVideoViewContentMode.Cover) {
      this.model.fit = ImageFit.Cover;
    } else if (mode === KRVideoViewContentMode.Stretch) {
      this.model.fit = ImageFit.Fill;
    } else {
      this.model.fit = ImageFit.Contain;
    }
  }

  setMuted(muted: boolean): void {
    // Kuikly 传过来的实际是 0 / 1
    this.model.muted = muted ? true : false;
  }

  setRate(rate: number): void {
    this.model.rate = rate;
  }

  seekToTime(ms: number): void {
    if (!this.prepared) {
      this.pendingSeek = ms;
      return;
    }
    this.player.setCurrentTime(ms / 1000, SeekMode.Accurate);
  }

  /** `seekTo` = 毫秒#序号#跳转后是否播放 */
  setProp(propKey: string, propValue: KRValue | KuiklyRenderCallback): boolean {
    if (propKey !== 'seekTo') {
      return false;
    }
    const parts: string[] = String(propValue).split('#');
    this.seekToTime(Number(parts[0]));
    if (parts.length > 2 && parts[2] === '1') {
      this.play();
    }
    return true;
  }

  // ---- 组件回调 ----

  onPrepared(durationSeconds: number): void {
    this.prepared = true;
    this.totalMs = Math.round(durationSeconds * 1000);
    this.onTime(0);
    this.listeners.forEach((l) => l.onFirstFrameDidDisplay?.(this));
    if (this.pendingSeek >= 0) {
      this.seekToTime(this.pendingSeek);
      this.pendingSeek = -1;
    }
    if (this.wantPlay) {
      this.player.start();
    } else {
      this.onState(KRVideoPlayState.Paused);
    }
  }

  onState(state: KRVideoPlayState): void {
    this.listeners.forEach((l) => l.onPlayStateDidChanged?.(state, this));
  }

  /** ArkUI 的时间单位是秒，Kuikly 约定毫秒 */
  onTime(seconds: number): void {
    this.listeners.forEach((l) => l.onPlayTimeDidChanged?.(Math.round(seconds * 1000), this.totalMs, this));
  }
}

@Component
struct AppVideoComponent {
  @ObjectLink model: VideoModel;
  controller: AppVideoController | null = null;

  build() {
    Video({ src: this.model.src, controller: this.controller?.player, currentProgressRate: this.model.rate })
      .width('100%')
      .height('100%')
      .controls(false)
      .autoPlay(false)
      .muted(this.model.muted)
      .objectFit(this.model.fit)
      .backgroundColor(Color.Transparent)
      // 触摸留给上层的 Kuikly 控制条
      .hitTestBehavior(HitTestMode.None)
      .onPrepared((e) => this.controller?.onPrepared(e.duration))
      .onStart(() => this.controller?.onState(KRVideoPlayState.Playing))
      .onPause(() => this.controller?.onState(KRVideoPlayState.Paused))
      .onFinish(() => this.controller?.onState(KRVideoPlayState.PlayEnd))
      .onError(() => this.controller?.onState(KRVideoPlayState.Failed))
      .onUpdate((e) => this.controller?.onTime(e.time))
  }
}

@Builder
function buildVideo(view: KuiklyRenderBaseView) {
  AppVideoComponent({
    model: ((view as KRVideoView).controller as AppVideoController).model,
    controller: (view as KRVideoView).controller as AppVideoController
  })
}

export class AppKRVideoAdapter implements IKRVideoViewAdapter {
  createController(): IKRVideoViewController {
    return new AppVideoController();
  }

  createVideoView(ctx: UIContext, view: KuiklyRenderBaseView): ComponentContent<KuiklyRenderBaseView> {
    return new ComponentContent<KuiklyRenderBaseView>(ctx, wrapBuilder<[KuiklyRenderBaseView]>(buildVideo), view);
  }
}
