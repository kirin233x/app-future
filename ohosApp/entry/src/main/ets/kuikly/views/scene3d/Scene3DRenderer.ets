import {
  Camera, Color as SceneColor, Environment, EnvironmentBackgroundType, Geometry, Image as SceneImage, Light, LightType,
  MaterialType, MetallicRoughnessMaterial, Node, NodeType, Quaternion, SamplerAddressMode, SamplerFilter, Scene, Vec3, Vec4,
} from '@kit.ArkGraphics3D';
import { hilog } from '@kit.PerformanceAnalysisKit';
import { OrbitCamera, vec3 } from './OrbitCamera';
import { SceneFiles } from './SceneFiles';

const TURN_SECONDS = 0.7;

/** 场景目录里的 env.json */
interface SunInfo {
  direction: number[];
  color: number[];
  intensity: number;
}

export interface EnvironmentInfo {
  intensity: number;
  sun: SunInfo;
  sh: number[][];
}

/** 共享层 SceneRotation */
export interface SceneRotation {
  node: string;
  axis: number[];
  degrees: number;
}

class Turn {
  rest: Quaternion;
  axis: Vec3;
  from: number = 0;
  to: number = 0;
  now: number = 0;
  progress: number = 1;

  constructor(rest: Quaternion, axis: Vec3) {
    this.rest = rest;
    this.axis = axis;
  }
}

function multiply(a: Quaternion, b: Quaternion): Quaternion {
  return {
    x: a.w * b.x + a.x * b.w + a.y * b.z - a.z * b.y,
    y: a.w * b.y - a.x * b.z + a.y * b.w + a.z * b.x,
    z: a.w * b.z + a.x * b.y - a.y * b.x + a.z * b.w,
    w: a.w * b.w - a.x * b.x - a.y * b.y - a.z * b.z,
  };
}

function around(axis: Vec3, degrees: number): Quaternion {
  const half = degrees * Math.PI / 360;
  return { x: axis.x * Math.sin(half), y: axis.y * Math.sin(half), z: axis.z * Math.sin(half), w: Math.cos(half) };
}

/** 灯默认朝 -Z 照，转到 direction */
function facing(direction: number[]): Quaternion {
  const length = Math.hypot(direction[0], direction[1], direction[2]);
  const x = direction[0] / length;
  const y = direction[1] / length;
  const w = 1 - direction[2] / length;
  if (w < 0.0001) {
    return { x: 0, y: 1, z: 0, w: 0 };
  }
  const size = Math.hypot(x, y, w);
  return { x: y / size, y: -x / size, z: 0, w: w / size };
}

function linear(hex: string): SceneColor {
  const value = parseInt(hex.substring(1), 16);
  const channel = (shift: number): number => Math.pow(((value >> shift) & 0xff) / 255, 2.2);
  return { r: channel(16), g: channel(8), b: channel(0), a: 1 };
}

/** ArkGraphics 3D 渲染。Android / iOS 的对应实现是 Scene3DRenderer.kt、Scene3DCore.cpp；光照算法不同，画面颜色会略有差别 */
export class Scene3DRenderer {
  readonly scene: Scene;
  private camera: Camera;
  private sun: Light;
  private environment: Environment | null = null;
  private background: string = 'transparent';
  private nodes: Map<string, Node> = new Map();
  private turns: Map<string, Turn> = new Map();
  private painted: Map<string, SceneImage> = new Map();
  private blanks: Map<string, SceneImage | null> = new Map();
  private hasSky: boolean = false;

  private constructor(scene: Scene, camera: Camera, sun: Light) {
    this.scene = scene;
    this.camera = camera;
    this.sun = sun;
    this.collect(scene.root);
  }

  /** 模型打不开时抛异常 */
  static async load(glb: string): Promise<Scene3DRenderer> {
    const scene = await SceneFiles.open(glb, (address: ResourceStr) => Scene3DRenderer.loadScene(address));
    const factory = scene.getResourceFactory();
    const camera = await factory.createCamera({ name: 'view' }, { msaa: true });
    camera.nearPlane = 0.1;
    camera.farPlane = 100;
    camera.enabled = true;
    const sun = await factory.createLight({ name: 'sun' }, LightType.DIRECTIONAL);
    // 只在有变化时出帧
    scene.renderFrame({ alwaysRender: false });
    return new Scene3DRenderer(scene, camera, sun);
  }

  /** 地址读不到时引擎不报错，而是给一个空场景（画面上只有背景、没有车），所以要看里面有没有东西 */
  private static async loadScene(address: ResourceStr): Promise<Scene> {
    const scene = await Scene.load(address);
    const count = Scene3DRenderer.countGeometry(scene.root);
    if (count === 0) {
      scene.destroy();
      throw new Error('加载出来是空的');
    }
    hilog.info(0x30, 'CarAI', 'scene3d model loaded: %{public}d parts', count);
    return scene;
  }

  private static countGeometry(node: Node | null): number {
    if (!node) {
      return 0;
    }
    let count = node.nodeType === NodeType.GEOMETRY ? 1 : 0;
    for (let i = 0; i < node.children.count(); i++) {
      count += Scene3DRenderer.countGeometry(node.children.get(i));
    }
    return count;
  }

  private collect(node: Node | null): void {
    if (!node) {
      return;
    }
    this.nodes.set(node.name, node);
    for (let i = 0; i < node.children.count(); i++) {
      this.collect(node.children.get(i));
    }
  }

  /** 反光图、背景图读不出来时不算失败：车照样显示，靠环境光系数和太阳照亮，背景透明 */
  async setEnvironment(ibl: string, skybox: string, info: EnvironmentInfo): Promise<void> {
    const next = await this.scene.getResourceFactory().createEnvironment({ name: 'environment' });
    const radiance = await this.tryImage('ibl', ibl);
    const sky = await this.tryImage('skybox', skybox);
    if (radiance) {
      next.radianceImage = radiance;
    }
    if (sky) {
      next.environmentImage = sky;
    }
    this.hasSky = sky !== null;
    next.irradianceCoefficients = info.sh.map((c: number[]) => vec3(c));
    this.environment = next;
    this.scene.environment = next;
    this.sun.color = { r: info.sun.color[0], g: info.sun.color[1], b: info.sun.color[2], a: 1 };
    // env.json 的亮度按 Filament 的曝光写；这里环境光固定为 1 倍，太阳按两者的比例换算
    this.sun.intensity = info.sun.intensity / info.intensity * Math.PI;
    this.sun.rotation = facing(info.sun.direction);
    this.applyBackground();
  }

  private image(name: string, path: string): Promise<SceneImage> {
    return SceneFiles.open(path, (address: ResourceStr) => this.scene.getResourceFactory().createImage({ name: name, uri: address }));
  }

  private async tryImage(name: string, path: string): Promise<SceneImage | null> {
    try {
      return await this.image(name, path);
    } catch (e) {
      hilog.error(0x30, 'CarAI', 'scene3d environment failed: %{public}s', String(e));
      return null;
    }
  }

  /** skybox / transparent / #RRGGBB，见 SceneStyle */
  setBackground(value: string): void {
    this.background = value;
    this.applyBackground();
  }

  private applyBackground(): void {
    const sky = this.background === 'skybox' && this.hasSky;
    if (this.environment) {
      this.environment.backgroundType = sky ? EnvironmentBackgroundType.BACKGROUND_CUBEMAP : EnvironmentBackgroundType.BACKGROUND_NONE;
    }
    this.camera.clearColor = this.background.startsWith('#') ? linear(this.background) : { r: 0, g: 0, b: 0, a: 0 };
  }

  rotate(rotation: SceneRotation, animate: boolean): void {
    const node = this.nodes.get(rotation.node);
    if (!node) {
      return;
    }
    let turn = this.turns.get(rotation.node);
    if (!turn) {
      const rest: Quaternion = { x: node.rotation.x, y: node.rotation.y, z: node.rotation.z, w: node.rotation.w };
      turn = new Turn(rest, vec3(rotation.axis));
      this.turns.set(rotation.node, turn);
    }
    if (turn.to === rotation.degrees) {
      return;
    }
    turn.axis = vec3(rotation.axis);
    turn.from = turn.now;
    turn.to = rotation.degrees;
    turn.progress = animate ? 0 : 1;
    if (!animate) {
      this.apply(node, turn);
    }
  }

  private apply(node: Node, turn: Turn): void {
    const t = turn.progress;
    turn.now = t >= 1 ? turn.to : turn.from + (turn.to - turn.from) * (t * t * (3 - 2 * t));
    node.rotation = multiply(turn.rest, around(turn.axis, turn.now));
  }

  /** 推进开合动画 dt 秒，返回是否还在动 */
  step(dt: number): boolean {
    let moving = false;
    this.turns.forEach((turn: Turn, name: string) => {
      if (turn.progress >= 1) {
        return;
      }
      turn.progress = Math.min(turn.progress + dt / TURN_SECONDS, 1);
      this.apply(this.nodes.get(name)!, turn);
      moving = moving || turn.progress < 1;
    });
    return moving;
  }

  /** 整车一个颜色：直接调材质颜色，不用生成图片 */
  setColor(material: string, color: string): void {
    const c = linear(color);
    this.paint(material, this.blank(material), { x: c.r, y: c.g, z: c.b, w: 1 });
    this.replace(material, null);
  }

  /** 贴一张本地图片；引擎读不出来时抛异常 */
  async setTexture(material: string, path: string): Promise<void> {
    const next = await this.image(material, path);
    this.blank(material);
    this.paint(material, next, { x: 1, y: 1, z: 1, w: 1 });
    this.replace(material, next);
  }

  /** 模型自带的白色底图，第一次用时记下来，换回纯色时要用 */
  private blank(material: string): SceneImage | null {
    if (!this.blanks.has(material)) {
      const parts = this.parts(material);
      this.blanks.set(material, parts.length > 0 ? parts[0].baseColor.image : null);
    }
    return this.blanks.get(material) ?? null;
  }

  private parts(material: string): MetallicRoughnessMaterial[] {
    const found: MetallicRoughnessMaterial[] = [];
    this.nodes.forEach((node: Node) => {
      if (node.nodeType !== NodeType.GEOMETRY) {
        return;
      }
      for (const part of (node as Geometry).mesh.subMeshes) {
        if (part.material.name === material && part.material.materialType === MaterialType.METALLIC_ROUGHNESS) {
          found.push(part.material as MetallicRoughnessMaterial);
        }
      }
    });
    return found;
  }

  private paint(material: string, picture: SceneImage | null, factor: Vec4): void {
    this.parts(material).forEach((part: MetallicRoughnessMaterial) => {
      part.baseColor = {
        image: picture,
        factor: factor,
        sampler: {
          magFilter: SamplerFilter.LINEAR,
          minFilter: SamplerFilter.LINEAR,
          mipMapMode: SamplerFilter.LINEAR,
          addressModeU: SamplerAddressMode.CLAMP_TO_EDGE,
          addressModeV: SamplerAddressMode.CLAMP_TO_EDGE,
        },
      };
    });
  }

  /** 换上新图之后才能释放旧图 */
  private replace(material: string, next: SceneImage | null): void {
    this.painted.get(material)?.destroy();
    if (next) {
      this.painted.set(material, next);
    } else {
      this.painted.delete(material);
    }
  }

  look(orbit: OrbitCamera, aspect: number): void {
    this.camera.fov = OrbitCamera.fov(aspect);
    this.camera.position = orbit.eye();
    this.camera.rotation = orbit.rotation();
  }

  /** x、y 是占画面的比例；空白处返回空串 */
  async pick(x: number, y: number): Promise<string> {
    const hits = await this.camera.raycast({ x: x, y: y }, {});
    return hits.length > 0 ? hits[0].node.name : '';
  }

  render(): void {
    this.scene.renderFrame({ alwaysRender: false });
  }

  destroy(): void {
    this.nodes.clear();
    this.turns.clear();
    this.scene.destroy();
  }
}
