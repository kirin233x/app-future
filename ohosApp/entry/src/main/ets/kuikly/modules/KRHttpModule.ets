import { KRAny, KuiklyRenderBaseModule, KuiklyRenderCallback } from '@kuikly-open/render';
import { http } from '@kit.NetworkKit';
import { BusinessError, deviceInfo } from '@kit.BasicServicesKit';
import { util } from '@kit.ArkTS';
import { fileIo as fs } from '@kit.CoreFileKit';
import { ModuleSupport } from './ModuleSupport';
import { AppGlobal } from '../AppGlobal';
import { DownloadFile } from './DownloadFile';

interface MultipartArg {
  name: string;
  value?: string;
  filePath?: string;
  fileName?: string;
  contentType?: string;
}

/** 按域名的证书配置：额外信任的 PEM 证书、公钥固定 sha256/<Base64> */
interface TlsArg {
  certificates?: string[];
  pins?: string[];
  /** 不校验证书；共享层只在调试包传 */
  skipVerify?: boolean;
}

interface RequestArgs {
  id?: string;
  method?: string;
  url?: string;
  headers?: Record<string, string>;
  timeout?: number;
  bodyBase64?: string;
  multipart?: MultipartArg[];
  downloadTo?: string;
  progress?: boolean;
  tls?: TlsArg;
  /** 断点续传：从这个位置接着写 */
  appendFrom?: number;
  /** 流式响应：分段回传 */
  stream?: boolean;
}

interface HttpEvent {
  event: string;
  status?: number;
  headers?: Object;
  bodyBase64?: string;
  savedPath?: string;
  bytes?: number;
  total?: number;
  code?: string;
  message?: string;
}

/**
 * 网络 Module（鸿蒙 @kit.NetworkKit http）。协议见 docs/modules/bridge.md（共享层实现 shared-core/.../bridge/ChannelServices.kt）：
 * - request：普通请求 request()；上传 multiFormDataList + dataSendProgress；下载 requestInStream 流式写文件
 * - cancel：destroy 对应请求
 * syncMode = false：运行在 UI 线程，结果通过回调（可多次：headers / chunk / progress / complete / error）
 */
export class KRHttpModule extends KuiklyRenderBaseModule {
  static readonly MODULE_NAME = 'KRHttpModule';
  private static readonly ERR_TIMEOUT = 2300028;
  /** 证书不可信、公钥不匹配（libcurl 错误码 + 2300000） */
  private static readonly ERR_TLS: number[] = [2300035, 2300051, 2300060, 2300077, 2300090];
  /** 已写入沙盒的证书：内容 → 文件路径 */
  private static certFiles: Map<string, string> = new Map();
  private requests: Map<string, http.HttpRequest> = new Map();
  private cancelled: Set<string> = new Set();
  /** 正在写的下载文件，取消时关掉 */
  private files: Map<string, DownloadFile> = new Map();

  syncMode(): boolean {
    return false;
  }

  call(method: string, params: KRAny, callback: KuiklyRenderCallback | null): KRAny {
    const args = ModuleSupport.parse<RequestArgs>(params);
    switch (method) {
      case 'request':
        this.request(args, callback);
        return null;
      case 'cancel':
        this.cancel(args.id ?? '');
        return null;
      default:
        return null;
    }
  }

  private cancel(id: string): void {
    const req = this.requests.get(id);
    if (req) {
      this.cancelled.add(id);
      this.requests.delete(id);
      req.destroy();
      this.files.get(id)?.close();
      this.files.delete(id);
    }
  }

  private static method(m: string): http.RequestMethod {
    switch (m.toUpperCase()) {
      case 'POST': return http.RequestMethod.POST;
      case 'PUT': return http.RequestMethod.PUT;
      case 'DELETE': return http.RequestMethod.DELETE;
      case 'HEAD': return http.RequestMethod.HEAD;
      case 'OPTIONS': return http.RequestMethod.OPTIONS;
      default: return http.RequestMethod.GET;
    }
  }

  private request(args: RequestArgs, callback: KuiklyRenderCallback | null): void {
    const id = args.id ?? '';
    const url = args.url ?? '';
    const timeoutMs = (args.timeout ?? 30) * 1000;
    const wantProgress = args.progress === true;
    const headers: Record<string, string> = args.headers ?? {};
    const emit = (e: HttpEvent) => ModuleSupport.reply(callback, e);
    const onError = (err: BusinessError) => {
      this.requests.delete(id);
      let code = 'network';
      if (this.cancelled.has(id)) {
        code = 'cancelled';
        this.cancelled.delete(id);
      } else if (err.code === KRHttpModule.ERR_TIMEOUT) {
        code = 'timeout';
      } else if (KRHttpModule.ERR_TLS.includes(err.code)) {
        code = 'tls';
      }
      const e: HttpEvent = { event: 'error', code: code, message: err.message ?? code };
      emit(e);
    };

    const httpRequest = http.createHttp();
    this.requests.set(id, httpRequest);
    // PATCH 不在 RequestMethod 中：以 POST 发送并带 X-HTTP-Method-Override
    if ((args.method ?? '').toUpperCase() === 'PATCH') {
      headers['X-HTTP-Method-Override'] = 'PATCH';
    }
    const options: http.HttpRequestOptions = {
      method: (args.method ?? '').toUpperCase() === 'PATCH' ? http.RequestMethod.POST : KRHttpModule.method(args.method ?? 'GET'),
      header: headers,
      connectTimeout: Math.min(timeoutMs, 60000),
      readTimeout: timeoutMs,
      expectDataType: http.HttpDataType.ARRAY_BUFFER,
    };

    if (args.tls) {
      try {
        KRHttpModule.applyTls(options, args.tls);
      } catch (e) {
        this.requests.delete(id);
        httpRequest.destroy();
        const ev: HttpEvent = { event: 'error', code: 'tls', message: (e as Error).message };
        emit(ev);
        return;
      }
    }

    if (args.multipart && args.multipart.length > 0) {
      // 上传
      headers['content-type'] = 'multipart/form-data';
      options.multiFormDataList = args.multipart.map((p: MultipartArg) => {
        const item: http.MultiFormData = { name: p.name, contentType: p.contentType ?? 'text/plain' };
        if (p.filePath) {
          item.filePath = p.filePath;
          item.remoteFileName = p.fileName ?? p.filePath.substring(p.filePath.lastIndexOf('/') + 1);
          item.contentType = p.contentType ?? 'application/octet-stream';
        } else {
          item.data = p.value ?? '';
        }
        return item;
      });
      if (wantProgress) {
        httpRequest.on('dataSendProgress', (info: http.DataSendProgressInfo) => {
          const e: HttpEvent = { event: 'progress', bytes: info.sendSize, total: info.totalSize };
          emit(e);
        });
      }
    } else if (args.bodyBase64) {
      options.extraData = new util.Base64Helper().decodeSync(args.bodyBase64).buffer;
    }

    if (args.downloadTo) {
      this.download(args, args.downloadTo, httpRequest, options, emit, onError);
      return;
    }
    if (args.stream === true) {
      this.stream(id, httpRequest, url, options, emit, onError);
      return;
    }

    httpRequest.request(url, options).then((resp: http.HttpResponse) => {
      this.requests.delete(id);
      httpRequest.destroy();
      const buf = resp.result instanceof ArrayBuffer ? resp.result as ArrayBuffer : new ArrayBuffer(0);
      const e: HttpEvent = {
        event: 'complete',
        status: resp.responseCode,
        headers: resp.header,
        bodyBase64: new util.Base64Helper().encodeToStringSync(new Uint8Array(buf)),
      };
      emit(e);
    }).catch((err: BusinessError) => {
      httpRequest.destroy();
      onError(err);
    });
  }

  /** caPath 只接受文件路径，设置后系统证书仍然有效；公钥固定只比对服务器自己的证书 */
  private static applyTls(options: http.HttpRequestOptions, tls: TlsArg): void {
    if (tls.skipVerify) {
      if (deviceInfo.sdkApiVersion < 18) {
        throw new Error('跳过证书校验需要鸿蒙 5.1（API 18）以上，请改为登记证书');
      }
      // 低版本 SDK 的类型里没有这个字段，不能直接写 options.remoteValidation
      const extra = options as Object as Record<string, Object>;
      extra['remoteValidation'] = 'skip';
      return;
    }
    const pem = (tls.certificates ?? []).join('\n');
    if (pem.length > 0) {
      let path = KRHttpModule.certFiles.get(pem);
      if (!path) {
        const dir = `${AppGlobal.filesDir}/certs`;
        if (!fs.accessSync(dir)) {
          fs.mkdirSync(dir, true);
        }
        path = `${dir}/${KRHttpModule.certFiles.size}.pem`;
        const file = fs.openSync(path, fs.OpenMode.CREATE | fs.OpenMode.WRITE_ONLY | fs.OpenMode.TRUNC);
        try {
          fs.writeSync(file.fd, pem);
        } finally {
          fs.closeSync(file);
        }
        KRHttpModule.certFiles.set(pem, path);
      }
      options.caPath = path;
    }
    if (tls.pins && tls.pins.length > 0) {
      options.certificatePinning = tls.pins.map((pin: string) => {
        const item: http.CertificatePinning = { publicKeyHash: pin.substring('sha256/'.length), hashAlgorithm: 'SHA-256' };
        return item;
      });
    }
  }

  /** 流式响应：分段回传。系统要到结束才给状态码，非 2xx 的内容也会分段回传，由共享层识别 */
  private stream(id: string, httpRequest: http.HttpRequest, url: string, options: http.HttpRequestOptions,
    emit: (e: HttpEvent) => void, onError: (err: BusinessError) => void): void {
    let responseHeaders: Object = new Object();
    httpRequest.on('headersReceive', (header: Object) => {
      responseHeaders = header;
      const e: HttpEvent = { event: 'headers', headers: header };
      emit(e);
    });
    httpRequest.on('dataReceive', (data: ArrayBuffer) => {
      const e: HttpEvent = { event: 'chunk', bodyBase64: new util.Base64Helper().encodeToStringSync(new Uint8Array(data)) };
      emit(e);
    });
    httpRequest.requestInStream(url, options).then((code: number) => {
      this.requests.delete(id);
      httpRequest.destroy();
      const e: HttpEvent = { event: 'complete', status: code, headers: responseHeaders, bodyBase64: '' };
      emit(e);
    }).catch((err: BusinessError) => {
      httpRequest.destroy();
      onError(err);
    });
  }

  private download(args: RequestArgs, savePath: string, httpRequest: http.HttpRequest, options: http.HttpRequestOptions,
    emit: (e: HttpEvent) => void, onError: (err: BusinessError) => void): void {
    const id = args.id ?? '';
    const appendFrom = args.appendFrom ?? 0;
    let responseHeaders: Object = new Object();
    let file: DownloadFile;
    try {
      file = new DownloadFile(savePath);
    } catch (e) {
      this.requests.delete(id);
      httpRequest.destroy();
      const ev: HttpEvent = { event: 'error', code: 'io', message: `无法写入 ${savePath}` };
      emit(ev);
      return;
    }
    this.files.set(id, file);
    httpRequest.on('headersReceive', (header: Object) => {
      responseHeaders = header;
      file.start(header, appendFrom);
      if (args.appendFrom !== undefined) {
        const e: HttpEvent = { event: 'headers', headers: header };
        emit(e);
      }
    });
    httpRequest.on('dataReceive', (data: ArrayBuffer) => {
      file.write(data);
    });
    if (args.progress === true) {
      httpRequest.on('dataReceiveProgress', (info: http.DataReceiveProgressInfo) => {
        const e: HttpEvent = { event: 'progress', bytes: file.base + info.receiveSize, total: info.totalSize > 0 ? file.base + info.totalSize : -1 };
        emit(e);
      });
    }
    httpRequest.requestInStream(args.url ?? '', options).then((code: number) => {
      this.requests.delete(id);
      this.files.delete(id);
      file.close();
      httpRequest.destroy();
      if (file.error.length > 0) {
        const ev: HttpEvent = { event: 'error', code: 'io', message: file.error };
        emit(ev);
        return;
      }
      const e: HttpEvent = { event: 'complete', status: code, headers: responseHeaders, bodyBase64: '', savedPath: savePath };
      emit(e);
    }).catch((err: BusinessError) => {
      this.files.delete(id);
      file.close();
      httpRequest.destroy();
      onError(err);
    });
  }
}
