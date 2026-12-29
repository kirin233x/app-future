import { KRAny, KRRecord, KuiklyRenderBaseView, KuiklyRenderCallback } from '@kuikly-open/render';
import { ComponentContent, FrameCallback } from '@kit.ArkUI';
import { util } from '@kit.ArkTS';
import { fileIo } from '@kit.CoreFileKit';
import { hilog } from '@kit.PerformanceAnalysisKit';
import { Scene } from '@kit.ArkGraphics3D';
import { AppGlobal } from '../../AppGlobal';
import { OrbitCamera, SceneCamera, vec3 } from './OrbitCamera';
import { EnvironmentInfo, Scene3DRenderer, SceneRotation } from './Scene3DRenderer';
import { SceneCanvas, SceneTexture } from './SceneCanvas';

const EVENTS: string[] = ['onReady', 'onError', 'onTap', 'onAnchors'];

/** 共享层 SceneStyle */
interface SceneStyle {
  environment: string;
  background: string;
}

/** 共享层 SceneAnchor */
interface SceneAnchor {
  id: string;
  position: number[];
}

class NextFrame extends FrameCallback {
  private work: (nanos: number) => void;

  constructor(work: (nanos: number) => void) {
    super();
    this.work = work;
  }

  onFrame(frameTimeInNano: number): void {
    this.work(frameTimeInNano);
  }
}

@Observed
class SceneHolder {
  scene: Scene | null = null;
}

/** 绝对路径从本地读，其余从安装包读 */
async function readText(path: string): Promise<string> {
  if (path.startsWith('/')) {
    return await fileIo.readText(path);
  }
  try {
    const bytes = await AppGlobal.context!.resourceManager.getRawFileContent(path);
    return util.TextDecoder.create('utf-8').decodeToString(bytes);
  } catch (e) {
    throw new Error(`安装包里没有 ${path}，先运行 ohosApp/build_shared.sh 再打包。${String(e)}`);
  }
}

/** 3D 模型（共享层 Scene3D 的鸿蒙落地）。协议见 docs/modules/scene3d.md，改动需三端同步 */
export class KRScene3DView extends KuiklyRenderBaseView {
  static readonly VIEW_NAME = 'KRScene3DView';
  readonly holder: SceneHolder = new SceneHolder();
  private events: Map<string, KuiklyRenderCallback> = new Map();
  private orbit: OrbitCamera = new OrbitCamera();
  private canvas: SceneCanvas = new SceneCanvas();
  private renderer: Scene3DRenderer | null = null;
  private model: string = '';
  private environment: string = '';
  private background: string = 'transparent';
  private rotations: SceneRotation[] = [];
  private anchors: SceneAnchor[] = [];
  private texture: SceneTexture | null = null;
  private painting: boolean = false;
  private started: boolean = false;
  private ready: boolean = false;
  private destroyed: boolean = false;
  private animate: boolean = true;
  private cameraSet: boolean = false;
  private frameQueued: boolean = false;
  private lastFrame: number = 0;
  private moving: boolean = false;
  private touching: boolean = false;
  private width: number = 0;
  private height: number = 0;

  createArkUIView(): ComponentContent<KuiklyRenderBaseView> {
    return new ComponentContent<KuiklyRenderBaseView>(this.getUIContext() as UIContext,
      wrapBuilder<[KuiklyRenderBaseView]>(buildSceneView), this);
  }

  setProp(propKey: string, propValue: KRAny | KuiklyRenderCallback): boolean {
    if (EVENTS.includes(propKey)) {
      this.events.set(propKey, propValue as KuiklyRenderCallback);
      return true;
    }
    switch (propKey) {
      case 'model':
        this.model = propValue as string;
        // 等同一批属性都设置完再启动，保证回调已经就绪
        setTimeout(() => { this.start(); }, 0);
        return true;
      case 'animate':
        this.animate = Number(propValue) === 1;
        return true;
      case 'scene':
        this.setScene(JSON.parse(propValue as string) as SceneStyle);
        return true;
      case 'camera':
        this.orbit.set(JSON.parse(propValue as string) as SceneCamera, this.animate && this.cameraSet);
        this.cameraSet = true;
        this.requestFrame();
        return true;
      case 'rotations':
        this.rotations = JSON.parse(propValue as string) as SceneRotation[];
        if (this.ready) {
          this.applyRotations(this.animate);
        }
        return true;
      case 'texture':
        this.texture = JSON.parse(propValue as string) as SceneTexture;
        if (this.ready) {
          this.applyTexture();
        }
        return true;
      case 'anchors':
        this.anchors = JSON.parse(propValue as string) as SceneAnchor[];
        this.emitAnchors();
        return true;
      default:
        return super.setProp(propKey, propValue);
    }
  }

  call(method: string, params: KRAny, callback: KuiklyRenderCallback | null): void {
    if (method !== 'pick') {
      super.call(method, params, callback);
      return;
    }
    const at = (params as string).split(',').map((v: string) => Number(v));
    this.pick(at[0], at[1]).then((node: string) => { callback?.({ 'node': node }); });
  }

  onDestroy(): void {
    this.destroyed = true;
    this.events.clear();
    this.holder.scene = null;
    this.renderer?.destroy();
    this.renderer = null;
    this.canvas.release();
    super.onDestroy();
  }

  private emit(name: string, data: KRRecord): void {
    this.events.get(name)?.(data);
  }

  // ---- 加载 ----

  private async start(): Promise<void> {
    if (this.started || this.destroyed) {
      return;
    }
    this.started = true;
    try {
      const manifest = await readText(`${this.model}/model.json`);
      const loaded = await Scene3DRenderer.load(`${this.model}/model.glb`);
      if (this.destroyed) {
        loaded.destroy();
        return;
      }
      this.renderer = loaded;
      try {
        await this.applyEnvironment();
      } catch (e) {
        // 没有场景车也能看，不当作失败
        hilog.error(0x30, 'CarAI', 'scene3d environment failed: %{public}s', String(e));
      }
      // 先摆好姿势和涂装，再告诉界面，避免先闪一下白车
      this.ready = true;
      this.applyRotations(false);
      await this.applyTexture();
      if (this.destroyed) {
        return;
      }
      this.holder.scene = loaded.scene;
      this.emit('onReady', { 'manifest': manifest });
      this.requestFrame();
    } catch (e) {
      this.emit('onError', { 'message': `模型打不开：${this.model}，${String(e)}` });
    }
  }

  private setScene(style: SceneStyle): void {
    const changed = style.environment !== this.environment;
    this.environment = style.environment;
    this.background = style.background;
    this.renderer?.setBackground(this.background);
    if (changed) {
      this.applyEnvironment().catch((e: Error) => { this.emit('onError', { 'message': `场景打不开：${e.message}` }); });
    }
    this.requestFrame();
  }

  private async applyEnvironment(): Promise<void> {
    const dir = this.environment;
    const target = this.renderer;
    if (!target || dir.length === 0) {
      return;
    }
    target.setBackground(this.background);
    const info = JSON.parse(await readText(`${dir}/env.json`)) as EnvironmentInfo;
    // 连续切换时只用最后一个
    if (dir !== this.environment || this.destroyed) {
      return;
    }
    await target.setEnvironment(`${dir}/ibl.ktx`, `${dir}/skybox.ktx`, info);
    this.requestFrame();
  }

  private applyRotations(animate: boolean): void {
    this.rotations.forEach((r: SceneRotation) => { this.renderer?.rotate(r, animate); });
    this.requestFrame();
  }

  /** 拖动时会连着来很多次：正在画时先记着，画完只补最新的一次 */
  private async applyTexture(): Promise<void> {
    if (this.painting) {
      return;
    }
    this.painting = true;
    try {
      let done: SceneTexture | null = null;
      while (this.texture && this.texture !== done && !this.destroyed) {
        done = this.texture;
        if (done.layers.length === 0) {
          this.renderer?.setColor(done.material, done.color);
        } else {
          await this.applyLayers(done);
        }
        this.requestFrame();
      }
    } catch (e) {
      this.emit('onError', { 'message': `涂装画不出来：${String(e)}` });
    } finally {
      this.painting = false;
    }
  }

  /** 图片贴不上时退回底色：车还能看、能控，不能因为一张贴图让整个 3D 画面打不开 */
  private async applyLayers(texture: SceneTexture): Promise<void> {
    try {
      const path = await this.canvas.draw(texture);
      if (!this.destroyed) {
        await this.renderer?.setTexture(texture.material, path);
      }
    } catch (e) {
      hilog.error(0x30, 'CarAI', 'scene3d paint failed: %{public}s', String(e));
      if (!this.destroyed) {
        this.renderer?.setColor(texture.material, texture.color);
      }
    }
  }

  // ---- 出帧：只在有变化时画 ----

  onSize(width: number, height: number): void {
    this.width = width;
    this.height = height;
    this.requestFrame();
  }

  private requestFrame(): void {
    if (this.frameQueued || this.destroyed || !this.renderer || this.width <= 0 || this.height <= 0) {
      return;
    }
    this.frameQueued = true;
    (this.getUIContext() as UIContext).postFrameCallback(new NextFrame((nanos: number) => { this.onFrame(nanos); }));
  }

  private onFrame(nanos: number): void {
    this.frameQueued = false;
    const target = this.renderer;
    if (!target || this.destroyed) {
      return;
    }
    // 停了一会儿再动时按一帧算，不会一下跳到终点
    const dt = Math.min(Math.max((nanos - this.lastFrame) / 1e9, 0), 0.05);
    this.lastFrame = nanos;
    const turning = target.step(dt);
    const gliding = this.orbit.step(dt);
    target.look(this.orbit, this.width / this.height);
    target.render();
    this.setMoving(turning || gliding || this.touching);
    if (turning || gliding) {
      this.requestFrame();
    }
  }

  private setMoving(value: boolean): void {
    if (value && !this.moving) {
      this.moving = true;
      this.emit('onAnchors', { 'moving': true });
    } else if (!value) {
      this.moving = false;
      this.emitAnchors();
    }
  }

  private emitAnchors(): void {
    if (!this.ready || this.moving || this.anchors.length === 0 || this.width <= 0 || this.height <= 0) {
      return;
    }
    const items = this.anchors.map((a: SceneAnchor): KRRecord => {
      const point = vec3(a.position);
      const at = this.orbit.project(point, this.width / this.height);
      const item: KRRecord = {
        'id': a.id,
        'x': (at?.x ?? 0) * this.width,
        'y': (at?.y ?? 0) * this.height,
        'visible': at !== null && this.orbit.faces(point),
      };
      return item;
    });
    this.emit('onAnchors', { 'moving': false, 'items': items });
  }

  private async pick(x: number, y: number): Promise<string> {
    if (!this.ready || !this.renderer || x < 0 || y < 0 || x > this.width || y > this.height) {
      return '';
    }
    return this.renderer.pick(x / this.width, y / this.height).catch(() => '');
  }

  // ---- 手势 ----

  onTouchStart(): void {
    this.touching = true;
    this.orbit.stop();
  }

  onDrag(dx: number, dy: number): void {
    this.orbit.drag(dx, dy);
    this.requestFrame();
  }

  onZoom(factor: number): void {
    this.orbit.zoom(factor);
    this.requestFrame();
  }

  onTouchEnd(vx: number, vy: number): void {
    this.touching = false;
    if (this.animate) {
      this.orbit.fling(vx, vy);
    }
    this.requestFrame();
  }

  onTapped(x: number, y: number): void {
    this.pick(x, y).then((node: string) => { this.emit('onTap', { 'node': node }); });
  }
}

@Component
struct SceneComponent {
  renderView: KRScene3DView | null = null;
  @ObjectLink holder: SceneHolder;
  private lastX: number = 0;
  private lastY: number = 0;
  private lastScale: number = 1;

  build() {
    Stack() {
      if (this.holder.scene) {
        // 上面要叠标签、背景可以透明，所以用 TEXTURE
        Component3D({ scene: this.holder.scene, modelType: ModelType.TEXTURE })
          .width('100%')
          .height('100%')
      }
    }
    .width('100%')
    .height('100%')
    .onSizeChange((_, size: SizeOptions) => { this.renderView?.onSize(Number(size.width), Number(size.height)); })
    .gesture(
      GestureGroup(GestureMode.Exclusive,
        PinchGesture({ fingers: 2 })
          .onActionStart(() => { this.lastScale = 1; this.renderView?.onTouchStart(); })
          .onActionUpdate((e: GestureEvent) => {
            this.renderView?.onZoom(e.scale / this.lastScale);
            this.lastScale = e.scale;
          })
          .onActionEnd(() => { this.renderView?.onTouchEnd(0, 0); })
          .onActionCancel(() => { this.renderView?.onTouchEnd(0, 0); }),
        PanGesture({ fingers: 1 })
          .onActionStart(() => { this.lastX = 0; this.lastY = 0; this.renderView?.onTouchStart(); })
          .onActionUpdate((e: GestureEvent) => {
            this.renderView?.onDrag(e.offsetX - this.lastX, e.offsetY - this.lastY);
            this.lastX = e.offsetX;
            this.lastY = e.offsetY;
          })
          .onActionEnd((e: GestureEvent) => { this.renderView?.onTouchEnd(e.velocityX, e.velocityY); })
          .onActionCancel(() => { this.renderView?.onTouchEnd(0, 0); }),
        TapGesture().onAction((e: GestureEvent) => {
          const finger = e.fingerList[0];
          this.renderView?.onTapped(finger.localX, finger.localY);
        })
      )
    )
  }
}

@Builder
function buildSceneView(view: KuiklyRenderBaseView) {
  SceneComponent({ renderView: view as KRScene3DView, holder: (view as KRScene3DView).holder })
}
