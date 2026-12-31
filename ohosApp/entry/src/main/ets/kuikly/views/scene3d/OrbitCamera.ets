import { Quaternion, Vec2, Vec3 } from '@kit.ArkGraphics3D';

const RADIANS = Math.PI / 180;
const DEGREES_PER_VP = 0.35;
// 不能钻到地面以下，也不能翻过头顶
const MIN_PITCH = 1;
const MAX_PITCH = 75;
const FOV = 32;
const MIN_ASPECT = 1.3;

/** 共享层 SceneCamera */
export interface SceneCamera {
  target: number[];
  yaw: number;
  pitch: number;
  distance: number;
  minDistance: number;
  maxDistance: number;
  jump?: boolean;
}

/** 共享层 SceneMove */
export interface SceneMove {
  to: number[];
  from?: number[] | null;
  seconds: number;
  speedUp: boolean;
}

function clamp(value: number, min: number, max: number): number {
  return Math.min(Math.max(value, min), max);
}

export function vec3(v: number[]): Vec3 {
  return { x: v[0], y: v[1], z: v[2] };
}

/** 绕着目标点转的镜头：拖动、缩放、松手后的惯性、自动转到指定角度。与 Android 的 view/scene3d/OrbitCamera.kt 数值一致 */
export class OrbitCamera {
  /** 镜头看向的点。模型挪开时镜头反着平移，模型和背景都不用动 */
  target: Vec3 = { x: 0, y: 0, z: 0 };
  private center: number[] = [0, 0, 0];
  private shift: number[] = [0, 0, 0];
  private moveFrom: number[] = [0, 0, 0];
  private moveGoal: SceneMove | null = null;
  private moveTime: number = 0;
  yaw: number = 35;
  pitch: number = 12;
  distance: number = 7;
  private minDistance: number = 4;
  private maxDistance: number = 10;
  private spinYaw: number = 0;
  private spinPitch: number = 0;
  private goal: number[] | null = null;

  set(next: SceneCamera, animate: boolean): void {
    this.center = next.target;
    this.place(this.shift);
    this.minDistance = next.minDistance;
    this.maxDistance = next.maxDistance;
    const pitch = clamp(next.pitch, MIN_PITCH, MAX_PITCH);
    const distance = clamp(next.distance, this.minDistance, this.maxDistance);
    this.stop();
    if (animate) {
      // 走近的那一边，不绕远路
      const turn = ((next.yaw - this.yaw) % 360 + 540) % 360 - 180;
      this.goal = [this.yaw + turn, pitch, distance];
    } else {
      this.yaw = next.yaw;
      this.pitch = pitch;
      this.distance = distance;
    }
  }

  private place(shift: number[]): void {
    this.shift = shift;
    this.target = vec3(this.center.map((v: number, i: number) => v - shift[i]));
  }

  /** 模型移到别处，见共享层 SceneMove。animate 为 false 时直接到位 */
  move(next: SceneMove, animate: boolean): void {
    this.moveFrom = next.from ?? this.shift;
    this.moveTime = 0;
    this.moveGoal = animate && next.seconds > 0 ? next : null;
    this.place(this.moveGoal ? this.moveFrom : next.to);
  }

  /** 手指移动了多少 vp */
  drag(dx: number, dy: number): void {
    this.goal = null;
    this.yaw -= dx * DEGREES_PER_VP;
    this.pitch = clamp(this.pitch + dy * DEGREES_PER_VP, MIN_PITCH, MAX_PITCH);
  }

  /** 松手时的速度，vp / 秒 */
  fling(vx: number, vy: number): void {
    this.spinYaw = -vx * DEGREES_PER_VP;
    this.spinPitch = vy * DEGREES_PER_VP;
  }

  zoom(factor: number): void {
    this.goal = null;
    this.distance = clamp(this.distance / factor, this.minDistance, this.maxDistance);
  }

  stop(): void {
    this.spinYaw = 0;
    this.spinPitch = 0;
    this.goal = null;
  }

  /** 前进 dt 秒，返回是否还在动 */
  step(dt: number): boolean {
    const m = this.moveGoal;
    if (m) {
      this.moveTime += dt;
      const t = Math.min(this.moveTime / m.seconds, 1);
      const k = m.speedUp ? t * t * t : 1 - (1 - t) * (1 - t) * (1 - t);
      this.place(this.moveFrom.map((v: number, i: number) => v + (m.to[i] - v) * k));
      if (t >= 1) {
        this.moveGoal = null;
      }
    }
    return this.turn(dt) || m !== null;
  }

  private turn(dt: number): boolean {
    const g = this.goal;
    if (g) {
      const k = Math.min(dt * 7, 1);
      this.yaw += (g[0] - this.yaw) * k;
      this.pitch += (g[1] - this.pitch) * k;
      this.distance += (g[2] - this.distance) * k;
      if (Math.abs(g[0] - this.yaw) < 0.05 && Math.abs(g[1] - this.pitch) < 0.05 && Math.abs(g[2] - this.distance) < 0.005) {
        this.goal = null;
      }
      return this.goal !== null;
    }
    if (Math.abs(this.spinYaw) < 2 && Math.abs(this.spinPitch) < 2) {
      return false;
    }
    this.yaw += this.spinYaw * dt;
    this.pitch = clamp(this.pitch + this.spinPitch * dt, MIN_PITCH, MAX_PITCH);
    const keep = Math.max(1 - dt * 4, 0);
    this.spinYaw *= keep;
    this.spinPitch *= keep;
    return true;
  }

  eye(): Vec3 {
    const y = this.yaw * RADIANS;
    const p = this.pitch * RADIANS;
    return {
      x: this.target.x + Math.sin(y) * Math.cos(p) * this.distance,
      y: this.target.y + Math.sin(p) * this.distance,
      z: this.target.z + Math.cos(y) * Math.cos(p) * this.distance,
    };
  }

  /** 镜头的朝向：先绕竖轴转 yaw，再低头 pitch */
  rotation(): Quaternion {
    const y = this.yaw * RADIANS / 2;
    const p = -this.pitch * RADIANS / 2;
    return {
      x: Math.cos(y) * Math.sin(p),
      y: Math.sin(y) * Math.cos(p),
      z: -Math.sin(y) * Math.sin(p),
      w: Math.cos(y) * Math.cos(p),
    };
  }

  /** point 朝着镜头；背对镜头的点被车身挡着，不显示标签 */
  faces(point: Vec3): boolean {
    const eye = this.eye();
    const ox = point.x - this.target.x;
    const oy = point.y - this.target.y;
    const oz = point.z - this.target.z;
    const tx = eye.x - point.x;
    const ty = eye.y - point.y;
    const tz = eye.z - point.z;
    const size = Math.sqrt((ox * ox + oy * oy + oz * oz) * (tx * tx + ty * ty + tz * tz));
    return size === 0 || (ox * tx + oy * ty + oz * tz) / size > -0.15;
  }

  /** 竖直视角（弧度）。画面比 1.3:1 更窄时放宽，保证车头车尾都在画面里 */
  static fov(aspect: number): number {
    return 2 * Math.atan(Math.tan(FOV / 2 * RADIANS) * Math.max(1, MIN_ASPECT / aspect));
  }

  /** 世界坐标 → 占画面的比例，左上角为 0；在镜头后面返回 null。API 22 没有投影矩阵接口，自己算 */
  project(point: Vec3, aspect: number): Vec2 | null {
    const eye = this.eye();
    const y = this.yaw * RADIANS;
    const p = this.pitch * RADIANS;
    const dx = point.x - eye.x;
    const dy = point.y - eye.y;
    const dz = point.z - eye.z;
    const right = dx * Math.cos(y) - dz * Math.sin(y);
    const flat = dx * Math.sin(y) + dz * Math.cos(y);
    const up = dy * Math.cos(p) - flat * Math.sin(p);
    const depth = -(flat * Math.cos(p) + dy * Math.sin(p));
    if (depth <= 0) {
      return null;
    }
    const half = Math.tan(OrbitCamera.fov(aspect) / 2) * depth;
    return { x: right / (half * aspect) * 0.5 + 0.5, y: 0.5 - up / half * 0.5 };
  }
}
