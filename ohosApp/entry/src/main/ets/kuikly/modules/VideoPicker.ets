import { KuiklyRenderCallback } from '@kuikly-open/render';
import { photoAccessHelper } from '@kit.MediaLibraryKit';
import { camera, cameraPicker } from '@kit.CameraKit';
import { media } from '@kit.MediaKit';
import { image } from '@kit.ImageKit';
import { fileIo as fs } from '@kit.CoreFileKit';
import { common } from '@kit.AbilityKit';
import { AppGlobal } from '../AppGlobal';
import { fail, ModuleSupport } from './ModuleSupport';

export interface VideoArgs {
  source?: string;
  maxCount?: number;
  maxBytes?: number;
  maxSeconds?: number;
}

interface PickedVideo {
  path: string;
  cover: string;
  width: number;
  height: number;
  durationMs: number;
  size: number;
  mimeType: string;
}

interface VideoResult {
  ok: boolean;
  videos: PickedVideo[];
}

/** 选视频 / 拍视频（KRMediaModule.pickVideos）。协议见 docs/modules/bridge.md。复制到 cacheDir/picked 并取第一帧做封面，不压缩 */
export class VideoPicker {
  static async pick(a: VideoArgs, callback: KuiklyRenderCallback | null): Promise<void> {
    const uris = a.source === 'camera' ? await VideoPicker.capture(a.maxSeconds ?? 60) : await VideoPicker.album(a.maxCount ?? 1);
    if (uris.length === 0) {
      ModuleSupport.reply(callback, fail('cancelled', '已取消'));
      return;
    }
    const maxBytes = a.maxBytes ?? Number.MAX_SAFE_INTEGER;
    const files = uris.map((uri: string) => fs.openSync(uri, fs.OpenMode.READ_ONLY));
    try {
      if (files.some((f: fs.File) => fs.statSync(f.fd).size > maxBytes)) {
        ModuleSupport.reply(callback, fail('too_large', '视频太大'));
        return;
      }
      const result: VideoResult = { ok: true, videos: [] };
      for (let i = 0; i < files.length; i++) {
        result.videos.push(await VideoPicker.save(files[i], uris[i], i));
      }
      ModuleSupport.reply(callback, result);
    } finally {
      files.forEach((f: fs.File) => fs.closeSync(f));
    }
  }

  private static async album(maxCount: number): Promise<string[]> {
    const options = new photoAccessHelper.PhotoSelectOptions();
    options.MIMEType = photoAccessHelper.PhotoViewMIMETypes.VIDEO_TYPE;
    options.maxSelectNumber = Math.min(Math.max(maxCount, 1), 9);
    return (await new photoAccessHelper.PhotoViewPicker().select(options)).photoUris;
  }

  private static async capture(maxSeconds: number): Promise<string[]> {
    const profile: cameraPicker.PickerProfile = {
      cameraPosition: camera.CameraPosition.CAMERA_POSITION_BACK, videoDuration: maxSeconds,
    };
    const r = await cameraPicker.pick(AppGlobal.context as common.Context, [cameraPicker.PickerMediaType.VIDEO], profile);
    return r.resultCode === 0 && r.resultUri ? [r.resultUri] : [];
  }

  private static async save(file: fs.File, uri: string, index: number): Promise<PickedVideo> {
    const dir = `${AppGlobal.cacheDir}/picked`;
    if (!fs.accessSync(dir)) {
      fs.mkdirSync(dir, true);
    }
    const dot = uri.lastIndexOf('.');
    const ext = dot > uri.lastIndexOf('/') ? uri.substring(dot + 1).toLowerCase() : 'mp4';
    const base = `${dir}/video_${Date.now()}_${index}`;
    const path = `${base}.${ext}`;
    await fs.copyFile(file.fd, path);

    const target = fs.openSync(path, fs.OpenMode.READ_ONLY);
    const reader = await media.createAVMetadataExtractor();
    const video: PickedVideo = {
      path: path, cover: '', width: 0, height: 0, durationMs: 0, size: fs.statSync(path).size,
      mimeType: ext === 'mov' ? 'video/quicktime' : 'video/mp4',
    };
    try {
      reader.fdSrc = { fd: target.fd };
      const info = await reader.fetchMetadata();
      const rotated = Number(info.videoOrientation ?? 0) % 180 !== 0;
      const width = Number(info.videoWidth ?? 0);
      const height = Number(info.videoHeight ?? 0);
      video.width = rotated ? height : width;
      video.height = rotated ? width : height;
      video.durationMs = Number(info.duration ?? 0);
      video.cover = await VideoPicker.cover(target.fd, `${base}.jpg`);
    } finally {
      await reader.release();
      fs.closeSync(target);
    }
    return video;
  }

  /** 取不到第一帧时返回空，不影响选视频 */
  private static async cover(fd: number, path: string): Promise<string> {
    const generator = await media.createAVImageGenerator();
    try {
      generator.fdSrc = { fd: fd };
      const frame = await generator.fetchFrameByTime(0, media.AVImageQueryOptions.AV_IMAGE_QUERY_NEXT_SYNC, {});
      const packer = image.createImagePacker();
      const data = await packer.packing(frame, { format: 'image/jpeg', quality: 80 });
      packer.release();
      frame.release();
      const out = fs.openSync(path, fs.OpenMode.CREATE | fs.OpenMode.WRITE_ONLY | fs.OpenMode.TRUNC);
      fs.writeSync(out.fd, data);
      fs.closeSync(out);
      return path;
    } catch (e) {
      return '';
    } finally {
      await generator.release();
    }
  }
}
