import { KRAny, KuiklyRenderBaseModule, KuiklyRenderCallback } from '@kuikly-open/render';
import { fileIo as fs, statfs } from '@kit.CoreFileKit';
import { AppGlobal } from '../AppGlobal';
import { fail, ModuleSupport } from './ModuleSupport';

interface StorageArgs {
  dirs?: string[];
  olderThanMs?: number;
  image?: boolean;
  web?: boolean;
}

interface UsageResult {
  ok: boolean;
  image: number;
  web: number;
  dirs: number[];
  app: number;
  free: number;
  total: number;
}

interface OkResult {
  ok: boolean;
}

/**
 * 存储统计与清理 Module（异步单次）。协议见 docs/modules/bridge.md。
 * 系统图片组件把磁盘缓存直接放在缓存目录里，没有查询大小和清理的接口，所以按文件统计：
 * 缓存目录下的散文件和 image 开头的目录算图片缓存，web 目录算网页缓存。
 */
export class KRStorageModule extends KuiklyRenderBaseModule {
  static readonly MODULE_NAME = 'KRStorageModule';

  syncMode(): boolean {
    return false;
  }

  call(method: string, params: KRAny, callback: KuiklyRenderCallback | null): KRAny {
    const a = ModuleSupport.parse<StorageArgs>(params);
    const reply = (work: Promise<Object>): void => {
      work.then((r: Object) => ModuleSupport.reply(callback, r))
        .catch((e: Error) => ModuleSupport.reply(callback, fail('io', e.message ?? 'io')));
    };
    switch (method) {
      case 'usage':
        reply(this.usage(a.dirs ?? []));
        break;
      case 'clean':
        reply(this.clean(a));
        break;
      default:
        break;
    }
    return null;
  }

  /** 进程级缓存目录（网页内核用）和 Ability 的缓存目录 */
  private static cacheRoots(): string[] {
    const app = AppGlobal.context?.getApplicationContext().cacheDir ?? '';
    return app.length > 0 && app !== AppGlobal.cacheDir ? [AppGlobal.cacheDir, app] : [AppGlobal.cacheDir];
  }

  private static async imageCache(): Promise<string[]> {
    const found: string[] = [];
    for (const root of KRStorageModule.cacheRoots()) {
      for (const name of await KRStorageModule.list(root)) {
        const path = `${root}/${name}`;
        if (name.startsWith('image') || !(await fs.stat(path)).isDirectory()) {
          found.push(path);
        }
      }
    }
    return found;
  }

  private static webCache(): string[] {
    return KRStorageModule.cacheRoots().map((root: string) => `${root}/web`);
  }

  private async usage(dirs: string[]): Promise<Object> {
    const ctx = AppGlobal.context;
    const sizes: number[] = [];
    for (const dir of dirs) {
      sizes.push(await KRStorageModule.size(dir));
    }
    const roots = KRStorageModule.cacheRoots();
    if (ctx) {
      roots.push(ctx.filesDir, ctx.databaseDir, ctx.preferencesDir, ctx.tempDir);
    }
    const r: UsageResult = {
      ok: true,
      image: await KRStorageModule.sum(await KRStorageModule.imageCache()),
      web: await KRStorageModule.sum(KRStorageModule.webCache()),
      dirs: sizes,
      app: await KRStorageModule.sum(roots),
      free: await statfs.getFreeSize(AppGlobal.filesDir),
      total: await statfs.getTotalSize(AppGlobal.filesDir),
    };
    return r;
  }

  private async clean(a: StorageArgs): Promise<Object> {
    const limit = a.olderThanMs ?? 0;
    const before = Date.now() - limit;
    for (const dir of a.dirs ?? []) {
      for (const name of await KRStorageModule.list(dir)) {
        const path = `${dir}/${name}`;
        // mtime 单位是秒
        if (limit <= 0 || (await fs.stat(path)).mtime * 1000 < before) {
          await KRStorageModule.remove(path);
        }
      }
    }
    const caches: string[] = a.image === true ? await KRStorageModule.imageCache() : [];
    if (a.web === true) {
      caches.push(...KRStorageModule.webCache());
    }
    for (const path of caches) {
      await KRStorageModule.remove(path);
    }
    const r: OkResult = { ok: true };
    return r;
  }

  private static async list(dir: string): Promise<string[]> {
    return (await fs.access(dir)) ? fs.listFile(dir) : [];
  }

  private static async sum(paths: string[]): Promise<number> {
    let total = 0;
    for (const path of paths) {
      total += await KRStorageModule.size(path);
    }
    return total;
  }

  private static async size(path: string): Promise<number> {
    if (!(await fs.access(path))) {
      return 0;
    }
    const stat = await fs.stat(path);
    if (!stat.isDirectory()) {
      return stat.size;
    }
    let total = 0;
    for (const name of await fs.listFile(path)) {
      total += await KRStorageModule.size(`${path}/${name}`);
    }
    return total;
  }

  private static async remove(path: string): Promise<void> {
    if (!(await fs.access(path))) {
      return;
    }
    if ((await fs.stat(path)).isDirectory()) {
      await fs.rmdir(path);
    } else {
      await fs.unlink(path);
    }
  }
}
