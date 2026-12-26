import { fileIo as fs } from '@kit.CoreFileKit';

/**
 * 正在下载的文件。系统回调里抛异常会闪退，写失败先记在 error 里，请求结束时再报告。
 * 系统要到结束才给状态码，是否接着写只能看 Content-Range；出错的响应也会写进来，由共享层丢弃。
 */
export class DownloadFile {
  /** 从哪个字节开始写的 */
  base: number = 0;
  error: string = '';
  private file: fs.File | null;
  private position: number = 0;
  private path: string;

  constructor(path: string) {
    this.path = path;
    const dir = path.substring(0, path.lastIndexOf('/'));
    if (dir.length > 0 && !fs.accessSync(dir)) {
      fs.mkdirSync(dir, true);
    }
    this.file = fs.openSync(path, fs.OpenMode.CREATE | fs.OpenMode.READ_WRITE);
  }

  /** 收到响应头：服务端按 appendFrom 返回时接着写，否则从头写。重定向时会调用多次，以最后一次为准 */
  start(headers: Object, appendFrom: number): void {
    const range = this.header(headers, 'content-range');
    this.base = 0;
    if (range.startsWith('bytes ') && !range.startsWith('bytes *')) {
      if (range.startsWith(`bytes ${appendFrom}-`) && fs.statSync(this.path).size >= appendFrom) {
        this.base = appendFrom;
      } else {
        this.error = `续传位置不一致：${range} / ${appendFrom}`;
      }
    }
    this.position = this.base;
  }

  write(data: ArrayBuffer): void {
    if (!this.file || this.error.length > 0) {
      return;
    }
    try {
      // 第一次写时才清掉后面的旧内容：重定向的响应不会动到已下载的部分
      if (this.position === this.base) {
        fs.truncateSync(this.file.fd, this.base);
      }
      fs.writeSync(this.file.fd, data, { offset: this.position });
      this.position += data.byteLength;
    } catch (e) {
      this.error = `写入失败：${(e as Error).message}`;
    }
  }

  close(): void {
    if (this.file) {
      fs.closeSync(this.file);
      this.file = null;
    }
  }

  private header(headers: Object, name: string): string {
    const map = headers as Record<string, string>;
    const key = Object.keys(map).find((k: string) => k.toLowerCase() === name);
    return key ? map[key] : '';
  }
}
