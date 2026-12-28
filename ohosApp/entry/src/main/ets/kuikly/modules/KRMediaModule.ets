import { KRAny, KuiklyRenderBaseModule, KuiklyRenderCallback } from '@kuikly-open/render';
import { photoAccessHelper } from '@kit.MediaLibraryKit';
import { cameraPicker, camera } from '@kit.CameraKit';
import { image } from '@kit.ImageKit';
import { fileIo, fileUri } from '@kit.CoreFileKit';
import { common } from '@kit.AbilityKit';
import { hilog } from '@kit.PerformanceAnalysisKit';
import { AppGlobal } from '../AppGlobal';
import { fail, ModuleSupport } from './ModuleSupport';
import { VideoArgs, VideoPicker } from './VideoPicker';

interface PickArgs {
  source?: string;
  maxCount?: number;
  maxSide?: number;
  quality?: number;
}

interface SaveArgs {
  path?: string;
}

interface SaveResult {
  ok: boolean;
}

interface PickedImage {
  path: string;
  width: number;
  height: number;
  size: number;
  mimeType: string;
}

interface PickResult {
  ok: boolean;
  images: PickedImage[];
}

/**
 * 选图 / 拍照 / 选视频（VideoPicker）Module（异步单次）。协议见 docs/modules/bridge.md（共享层实现 shared-core/.../bridge/ChannelServices.kt）。
 * - 相册：PhotoViewPicker（系统选择器，无需相册权限）
 * - 拍照：cameraPicker（系统相机，相机权限由共享层先申请）
 * - 压缩：ImageSource → 按 EXIF 摆正 + 长边缩放 → ImagePacker JPEG，写到 cacheDir/picked
 */
export class KRMediaModule extends KuiklyRenderBaseModule {
  static readonly MODULE_NAME = 'KRMediaModule';

  syncMode(): boolean {
    return false;
  }

  call(method: string, params: KRAny, callback: KuiklyRenderCallback | null): KRAny {
    if (method === 'pickImages') {
      const a = ModuleSupport.parse<PickArgs>(params);
      this.pick(a, callback).catch((e: Error) => ModuleSupport.reply(callback, fail('io', e.message ?? '读取图片失败')));
    }
    if (method === 'pickVideos') {
      VideoPicker.pick(ModuleSupport.parse<VideoArgs>(params), callback)
        .catch((e: Error) => ModuleSupport.reply(callback, fail('io', e.message ?? '读取视频失败')));
    }
    // 普通应用拿不到读相册的权限，共享层在鸿蒙上直接用上面的系统选择器，不会走到这里
    if (method === 'albums' || method === 'albumItems' || method === 'exportItem' || method === 'chooseMore') {
      ModuleSupport.reply(callback, fail('unsupported', '请使用系统选择器'));
    }
    if (method === 'saveToAlbum') {
      this.save(ModuleSupport.parse<SaveArgs>(params).path ?? '', callback)
        .catch((e: Error) => ModuleSupport.reply(callback, fail('io', e.message ?? '保存失败')));
    }
    return null;
  }

  /** 系统确认框授权保存，不需要相册权限 */
  private async save(path: string, callback: KuiklyRenderCallback | null): Promise<void> {
    const ctx = AppGlobal.context;
    if (!ctx) {
      ModuleSupport.reply(callback, fail('unavailable', '页面未就绪'));
      return;
    }
    const ext = path.includes('.') ? path.substring(path.lastIndexOf('.') + 1).toLowerCase() : 'jpg';
    const config: photoAccessHelper.PhotoCreationConfig = {
      title: `CarAI_${Date.now()}`, fileNameExtension: ext, photoType: photoAccessHelper.PhotoType.IMAGE,
    };
    const targets = await photoAccessHelper.getPhotoAccessHelper(ctx).showAssetsCreationDialog([fileUri.getUriFromPath(path)], [config]);
    if (targets.length === 0) {
      ModuleSupport.reply(callback, fail('cancelled', '已取消'));
      return;
    }
    const src = fileIo.openSync(path, fileIo.OpenMode.READ_ONLY);
    const out = fileIo.openSync(targets[0], fileIo.OpenMode.WRITE_ONLY);
    try {
      fileIo.copyFileSync(src.fd, out.fd);
    } finally {
      fileIo.closeSync(src);
      fileIo.closeSync(out);
    }
    const r: SaveResult = { ok: true };
    ModuleSupport.reply(callback, r);
  }

  private async pick(a: PickArgs, callback: KuiklyRenderCallback | null): Promise<void> {
    const ctx = AppGlobal.context;
    if (!ctx) {
      ModuleSupport.reply(callback, fail('unavailable', '页面未就绪'));
      return;
    }
    let uris: string[] = [];
    if (a.source === 'camera') {
      const profile: cameraPicker.PickerProfile = { cameraPosition: camera.CameraPosition.CAMERA_POSITION_BACK };
      const r = await cameraPicker.pick(ctx as common.Context, [cameraPicker.PickerMediaType.PHOTO], profile);
      if (r.resultCode === 0 && r.resultUri) {
        uris = [r.resultUri];
      }
    } else {
      const options = new photoAccessHelper.PhotoSelectOptions();
      options.MIMEType = photoAccessHelper.PhotoViewMIMETypes.IMAGE_TYPE;
      options.maxSelectNumber = Math.min(Math.max(a.maxCount ?? 1, 1), 9);
      const r = await new photoAccessHelper.PhotoViewPicker().select(options);
      uris = r.photoUris;
    }
    if (uris.length === 0) {
      ModuleSupport.reply(callback, fail('cancelled', '已取消'));
      return;
    }
    const images: PickedImage[] = [];
    for (let i = 0; i < uris.length; i++) {
      try {
        images.push(await KRMediaModule.compress(uris[i], i, a.maxSide ?? 1920, a.quality ?? 80));
      } catch (e) {
        hilog.warn(0x30, 'CarAI', 'compress failed %{public}s', JSON.stringify(e));
      }
    }
    if (images.length === 0) {
      ModuleSupport.reply(callback, fail('io', '读取图片失败'));
      return;
    }
    const result: PickResult = { ok: true, images: images };
    ModuleSupport.reply(callback, result);
  }

  private static async compress(uri: string, index: number, maxSide: number, quality: number): Promise<PickedImage> {
    const src = fileIo.openSync(uri, fileIo.OpenMode.READ_ONLY);
    const source = image.createImageSource(src.fd);
    try {
      const info = await source.getImageInfo();
      let rotate = 0;
      try {
        const o = await source.getImageProperty(image.PropertyKey.ORIENTATION);
        rotate = o.includes('90') ? (o.includes('270') ? 270 : 90) : (o.includes('180') ? 180 : 0);
      } catch (e) {
        rotate = 0;
      }
      const longSide = Math.max(info.size.width, info.size.height);
      const scale = maxSide > 0 && longSide > maxSide ? maxSide / longSide : 1;
      const opts: image.DecodingOptions = {
        desiredSize: { width: Math.floor(info.size.width * scale), height: Math.floor(info.size.height * scale) },
      };
      const pixelMap = await source.createPixelMap(opts);
      if (rotate !== 0) {
        await pixelMap.rotate(rotate);
      }
      const finalInfo = await pixelMap.getImageInfo();
      const packer = image.createImagePacker();
      const data = await packer.packing(pixelMap, { format: 'image/jpeg', quality: Math.min(Math.max(quality, 1), 100) });
      packer.release();
      pixelMap.release();
      const dir = `${AppGlobal.cacheDir}/picked`;
      if (!fileIo.accessSync(dir)) {
        fileIo.mkdirSync(dir, true);
      }
      const path = `${dir}/img_${Date.now()}_${index}.jpg`;
      const out = fileIo.openSync(path, fileIo.OpenMode.CREATE | fileIo.OpenMode.WRITE_ONLY | fileIo.OpenMode.TRUNC);
      fileIo.writeSync(out.fd, data);
      fileIo.closeSync(out);
      const picked: PickedImage = {
        path: path, width: finalInfo.size.width, height: finalInfo.size.height, size: data.byteLength, mimeType: 'image/jpeg',
      };
      return picked;
    } finally {
      source.release();
      fileIo.closeSync(src);
    }
  }
}
