import { IKuiklyRenderViewLifecycleCallback } from '@kuikly-open/render';
import BuildProfile from 'BuildProfile';

const MAX_SILENT = 3;

/**
 * 决定一个 Kuikly 页面出异常后要不要盖上错误页（与 Android 的 PageErrorGuard.kt 同一规则）。
 * 首帧失败：页面是白的，一定要显示。首帧之后渲染层拦下的异常，页面往往还能用：
 * 调试包显示堆栈便于发现，正式包只记录；同一页面反复出错才认为已经坏了。
 */
export class PageErrorGuard implements IKuiklyRenderViewLifecycleCallback {
  private loaded: boolean = false;
  private count: number = 0;
  /** 首帧之后回调一次 */
  onLoaded: (() => void) | null = null;

  shouldShow(): boolean {
    this.count++;
    return !this.loaded || BuildProfile.DEBUG || this.count >= MAX_SILENT;
  }

  onFirstFramePaint(): void {
    this.loaded = true;
    this.onLoaded?.();
    this.onLoaded = null;
  }

  onInit(): void {}

  onInitCoreStart(): void {}

  onInitCoreFinish(): void {}

  onInitContextStart(): void {}

  onInitContextFinish(): void {}

  onCreateInstanceStart(): void {}

  onCreateInstanceFinish(): void {}
}
