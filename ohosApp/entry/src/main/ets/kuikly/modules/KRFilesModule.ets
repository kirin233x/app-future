import { KRAny, KuiklyRenderBaseModule, KuiklyRenderCallback } from '@kuikly-open/render';
import { fileIo as fs } from '@kit.CoreFileKit';
import { AppGlobal } from '../AppGlobal';
import { ModuleSupport } from './ModuleSupport';

interface FileArgs {
  path?: string;
  /** move 的目标 */
  to?: string;
  text?: string;
  append?: boolean;
}

/** 沙盒文件 Module（同步，fileIo）。协议见 docs/modules/bridge.md（共享层实现 shared-core/.../bridge/ChannelServices.kt） */
export class KRFilesModule extends KuiklyRenderBaseModule {
  static readonly MODULE_NAME = 'KRFilesModule';

  syncMode(): boolean {
    return true;
  }

  call(method: string, params: KRAny, callback: KuiklyRenderCallback | null): KRAny {
    const args = ModuleSupport.parse<FileArgs>(params);
    const path = args.path ?? '';
    try {
      switch (method) {
        case 'cacheDir':
          return AppGlobal.cacheDir;
        case 'filesDir':
          return AppGlobal.filesDir;
        case 'exists':
          return fs.accessSync(path) ? '1' : '0';
        case 'readText':
          return fs.accessSync(path) ? fs.readTextSync(path) : '';
        case 'writeText':
          return this.writeText(path, args.text ?? '', args.append === true);
        case 'delete':
          return this.remove(path);
        case 'move':
          return this.move(path, args.to ?? '');
        case 'size':
          return fs.accessSync(path) ? String(fs.statSync(path).size) : '-1';
        case 'list':
          return JSON.stringify(fs.accessSync(path) ? fs.listFileSync(path).sort() : []);
        case 'mkdirs':
          if (!fs.accessSync(path)) {
            fs.mkdirSync(path, true);
          }
          return '1';
        default:
          return null;
      }
    } catch (e) {
      return method === 'size' ? '-1' : (method === 'readText' || method === 'list' ? '' : '0');
    }
  }

  private writeText(path: string, text: string, append: boolean): string {
    const dir = path.substring(0, path.lastIndexOf('/'));
    if (dir.length > 0 && !fs.accessSync(dir)) {
      fs.mkdirSync(dir, true);
    }
    const mode = fs.OpenMode.CREATE | fs.OpenMode.WRITE_ONLY | (append ? fs.OpenMode.APPEND : fs.OpenMode.TRUNC);
    const file = fs.openSync(path, mode);
    fs.writeSync(file.fd, text);
    fs.closeSync(file);
    return '1';
  }

  private move(from: string, to: string): string {
    const dir = to.substring(0, to.lastIndexOf('/'));
    if (dir.length > 0 && !fs.accessSync(dir)) {
      fs.mkdirSync(dir, true);
    }
    // 0：目标已存在时覆盖
    fs.moveFileSync(from, to, 0);
    return '1';
  }

  private remove(path: string): string {
    if (!fs.accessSync(path)) {
      return '0';
    }
    if (fs.statSync(path).isDirectory()) {
      fs.rmdirSync(path);
    } else {
      fs.unlinkSync(path);
    }
    return '1';
  }
}
