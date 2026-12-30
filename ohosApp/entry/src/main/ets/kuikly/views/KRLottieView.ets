import { KRAny, KRRecord, KuiklyRenderBaseView, KuiklyRenderCallback } from '@kuikly-open/render';
import { ComponentContent } from '@kit.ArkUI';
import lottie, { AnimationItem } from '@ohos/lottie';
import { readText } from './PackageFile';

const EVENTS: string[] = ['onFinish', 'onError'];
let nextId: number = 0;

/** Lottie 动画（共享层 AppLottie 的鸿蒙落地）。协议见 docs/modules/native-view.md，改动需三端同步 */
export class KRLottieView extends KuiklyRenderBaseView {
  static readonly VIEW_NAME = 'KRLottieView';
  readonly canvas: CanvasRenderingContext2D = new CanvasRenderingContext2D(new RenderingContextSettings(true));
  /** 库按名字销毁动画，每个视图一个名字 */
  private readonly name: string = `KRLottieView_${nextId++}`;
  private events: Map<string, KuiklyRenderCallback> = new Map();
  private item: AnimationItem | null = null;
  private source: string = '';
  private loop: boolean = true;
  private speed: number = 1;
  private progress: number = -1;
  private playing: boolean = false;
  private canvasReady: boolean = false;
  private ready: boolean = false;
  private finished: boolean = false;
  private destroyed: boolean = false;
  private applyQueued: boolean = false;

  createArkUIView(): ComponentContent<KuiklyRenderBaseView> {
    return new ComponentContent<KuiklyRenderBaseView>(this.getUIContext() as UIContext,
      wrapBuilder<[KuiklyRenderBaseView]>(buildLottieView), this);
  }

  setProp(propKey: string, propValue: KRAny | KuiklyRenderCallback): boolean {
    if (EVENTS.includes(propKey)) {
      this.events.set(propKey, propValue as KuiklyRenderCallback);
      return true;
    }
    switch (propKey) {
      case 'source':
        this.source = propValue as string;
        // 等同一批属性都设置完再加载，保证回调已经就绪
        setTimeout(() => { this.load(); }, 0);
        return true;
      case 'loop':
        this.loop = Number(propValue) === 1;
        if (this.item) {
          this.item.loop = this.loop;
        }
        return true;
      case 'speed':
        this.speed = Number(propValue);
        this.item?.setSpeed(this.speed);
        return true;
      case 'progress':
        this.progress = Number(propValue);
        this.applyLater();
        return true;
      case 'playing':
        this.playing = Number(propValue) === 1;
        this.applyLater();
        return true;
      default:
        return super.setProp(propKey, propValue);
    }
  }

  onDestroy(): void {
    this.destroyed = true;
    this.events.clear();
    this.release();
    super.onDestroy();
  }

  /** 画布可用时调用，之后每次尺寸变化也会再调用 */
  onCanvasReady(): void {
    if (!this.canvasReady) {
      this.canvasReady = true;
      this.load();
      return;
    }
    // 尺寸变化会清空画布，重新画出当前画面
    this.item?.resize();
    this.applyLater();
  }

  private async load(): Promise<void> {
    if (!this.canvasReady || this.destroyed || this.source.length === 0) {
      return;
    }
    const path = this.source;
    this.release();
    try {
      const data = JSON.parse(await readText(path)) as Object;
      // 等文件期间可能换了文件、页面关了，或者另一次加载先完成了
      if (this.destroyed || path !== this.source || this.item) {
        return;
      }
      this.canvas.imageSmoothingEnabled = true;
      this.canvas.imageSmoothingQuality = 'medium';
      const item = lottie.loadAnimation({
        container: this.canvas,
        renderer: 'canvas',
        loop: this.loop,
        autoplay: false,
        name: this.name,
        contentMode: 'Contain',
        animationData: data,
        // 什么时候停由共享层决定；默认的「看不见就不画」会让静止的一帧画不出来
        autoSkip: false
      });
      this.item = item;
      item.addEventListener('DOMLoaded', () => {
        if (this.item === item) {
          this.ready = true;
          item.setSpeed(this.speed);
          this.apply();
        }
      });
      item.addEventListener('complete', () => {
        this.finished = true;
        this.emit('onFinish', {});
      });
      item.addEventListener('data_failed', () => { this.fail(`动画内容有误：${path}`); });
      item.addEventListener('error', () => { this.fail(`动画播放出错：${path}`); });
    } catch (e) {
      if (!this.destroyed && path === this.source) {
        this.fail(String(e));
      }
    }
  }

  private release(): void {
    if (this.item) {
      this.item = null;
      lottie.destroy(this.name);
    }
    this.ready = false;
    this.finished = false;
  }

  private applyLater(): void {
    if (this.applyQueued) {
      return;
    }
    this.applyQueued = true;
    setTimeout(() => {
      this.applyQueued = false;
      this.apply();
    }, 0);
  }

  private apply(): void {
    const item = this.item;
    if (!item || !this.ready) {
      return;
    }
    if (this.progress >= 0) {
      // 总帧数那一帧已经超出范围，最后一帧要减一
      item.goToAndStop(this.progress * (item.totalFrames - 1), true);
    } else if (!this.playing) {
      item.pause();
    } else if (this.finished) {
      this.finished = false;
      item.goToAndPlay(0, true);
    } else {
      item.play();
    }
  }

  private fail(message: string): void {
    this.emit('onError', { 'message': message });
  }

  private emit(name: string, data: KRRecord): void {
    this.events.get(name)?.(data);
  }
}

@Component
struct LottieComponent {
  renderView: KRLottieView | null = null;

  build() {
    Canvas(this.renderView!.canvas)
      .width('100%')
      .height('100%')
      .backgroundColor(Color.Transparent)
      // 只负责显示，点击交给外层
      .hitTestBehavior(HitTestMode.None)
      .onReady(() => { this.renderView?.onCanvasReady(); })
  }
}

@Builder
function buildLottieView(view: KuiklyRenderBaseView) {
  LottieComponent({ renderView: view as KRLottieView })
}
