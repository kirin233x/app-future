import { LengthMetricsUnit } from '@kit.ArkUI';
import { util } from '@kit.ArkTS';
import { fileIo } from '@kit.CoreFileKit';
import { image } from '@kit.ImageKit';
import { AppGlobal } from '../../AppGlobal';

const MAX_SIZE = 4096;
const MAX_IMAGE = 1024;
const MAX_CACHED = 12;

/** 共享层 SceneLayer */
interface SceneLayer {
  image: string;
  area: number[];
  clip: number[];
  x: number;
  y: number;
  scale: number;
  rotation: number;
}

/** 共享层 SceneTexture */
export interface SceneTexture {
  material: string;
  size: number;
  color: string;
  layers: SceneLayer[];
}

/** 把共享层的 SceneTexture 画成一张图，存成文件交给 3D 引擎。算法三端一致，见 docs/modules/scene3d.md */
export class SceneCanvas {
  private static count: number = 0;
  // 拖动调整位置时会反复重画，解码过的图留着
  private images: Map<string, image.PixelMap> = new Map();
  private last: string = '';

  async draw(texture: SceneTexture): Promise<string> {
    const size = Math.min(Math.max(texture.size, 1), MAX_SIZE);
    const canvas = new OffscreenCanvas(size, size, LengthMetricsUnit.PX);
    const context = canvas.getContext('2d', new RenderingContextSettings(true));
    context.fillStyle = texture.color;
    context.fillRect(0, 0, size, size);
    for (const layer of texture.layers) {
      const picture = await this.load(layer.image);
      if (!picture) {
        continue;
      }
      const info = picture.getImageInfoSync().size;
      const area = layer.area.map((v: number) => v * size);
      const clip = layer.clip.map((v: number) => v * size);
      const scale = Math.max(area[2] / info.width, area[3] / info.height) * layer.scale;
      context.save();
      context.beginPath();
      context.rect(clip[0], clip[1], clip[2], clip[3]);
      context.clip();
      context.translate(area[0] + area[2] * layer.x, area[1] + area[3] * layer.y);
      context.rotate(layer.rotation * Math.PI / 180);
      context.scale(scale, scale);
      context.drawImage(picture, -info.width / 2, -info.height / 2, info.width, info.height);
      context.restore();
    }
    const result = context.getPixelMap(0, 0, size, size);
    const packer = image.createImagePacker();
    const data = await packer.packToData(result, { format: 'image/jpeg', quality: 92 });
    packer.release();
    result.release();
    return this.save(data);
  }

  release(): void {
    this.images.forEach((picture: image.PixelMap) => { picture.release(); });
    this.images.clear();
    if (this.last.length > 0) {
      fileIo.unlink(this.last).catch(() => {});
      this.last = '';
    }
  }

  /** 每次换一个文件名：同名文件引擎会直接用上次的结果 */
  private save(data: ArrayBuffer): string {
    const dir = `${AppGlobal.cacheDir}/scene3d`;
    if (!fileIo.accessSync(dir)) {
      fileIo.mkdirSync(dir, true);
    }
    const path = `${dir}/paint_${SceneCanvas.count++}.jpg`;
    const file = fileIo.openSync(path, fileIo.OpenMode.CREATE | fileIo.OpenMode.WRITE_ONLY | fileIo.OpenMode.TRUNC);
    fileIo.writeSync(file.fd, data);
    fileIo.closeSync(file);
    if (this.last.length > 0) {
      fileIo.unlink(this.last).catch(() => {});
    }
    this.last = path;
    return path;
  }

  /** 读不出来返回 null，跳过这一张 */
  private async load(source: string): Promise<image.PixelMap | null> {
    const cached = this.images.get(source);
    if (cached) {
      return cached;
    }
    try {
      const picture = await SceneCanvas.decode(source);
      if (this.images.size >= MAX_CACHED) {
        const oldest: string = this.images.keys().next().value as string;
        this.images.get(oldest)?.release();
        this.images.delete(oldest);
      }
      this.images.set(source, picture);
      return picture;
    } catch (e) {
      return null;
    }
  }

  private static async decode(source: string): Promise<image.PixelMap> {
    if (source.startsWith('data:image')) {
      const bytes = new util.Base64Helper().decodeSync(source.substring(source.indexOf('base64,') + 7));
      return SceneCanvas.read(image.createImageSource(bytes.buffer as ArrayBuffer));
    }
    const file = fileIo.openSync(source.startsWith('file://') ? source.substring(7) : source, fileIo.OpenMode.READ_ONLY);
    try {
      return await SceneCanvas.read(image.createImageSource(file.fd));
    } finally {
      fileIo.closeSync(file);
    }
  }

  private static async read(source: image.ImageSource): Promise<image.PixelMap> {
    try {
      const size = (await source.getImageInfo()).size;
      const scale = Math.min(MAX_IMAGE / Math.max(size.width, size.height), 1);
      const options: image.DecodingOptions = {
        desiredSize: { width: Math.round(size.width * scale), height: Math.round(size.height * scale) },
      };
      return await source.createPixelMap(options);
    } finally {
      source.release();
    }
  }
}
