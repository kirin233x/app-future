import { KRAny, KuiklyRenderBaseModule, KuiklyRenderCallback } from '@kuikly-open/render';
import { webSocket } from '@kit.NetworkKit';
import { BusinessError } from '@kit.BasicServicesKit';
import { ModuleSupport } from './ModuleSupport';

interface SocketArgs {
  id?: string;
  url?: string;
  headers?: Record<string, string>;
  text?: string;
}

interface SocketEvent {
  event: string;
  type?: string;
  text?: string;
  code?: number;
  reason?: string;
  message?: string;
}

/** WebSocket Module（异步多次）。协议见 docs/modules/bridge.md。重连、心跳在共享层的 SocketClient，这里只管一条连接 */
export class KRSocketModule extends KuiklyRenderBaseModule {
  static readonly MODULE_NAME = 'KRSocketModule';
  /** 进程级：send / close 可能来自另一条通道的 Module 实例 */
  private static sockets: Map<string, webSocket.WebSocket> = new Map();

  syncMode(): boolean {
    return false;
  }

  call(method: string, params: KRAny, callback: KuiklyRenderCallback | null): KRAny {
    const a = ModuleSupport.parse<SocketArgs>(params);
    const id = a.id ?? '';
    switch (method) {
      case 'open':
        this.open(id, a, callback);
        break;
      case 'send':
        KRSocketModule.sockets.get(id)?.send(a.text ?? '').catch(() => {});
        break;
      case 'close': {
        const ws = KRSocketModule.sockets.get(id);
        KRSocketModule.sockets.delete(id);
        ws?.close().catch(() => {});
        break;
      }
      default:
        break;
    }
    return null;
  }

  private open(id: string, a: SocketArgs, callback: KuiklyRenderCallback | null): void {
    const ws = webSocket.createWebSocket();
    KRSocketModule.sockets.set(id, ws);
    /** 出错后系统还会再报一次 close，只取第一个 */
    const finish = (e: SocketEvent): void => {
      if (KRSocketModule.sockets.get(id) === ws) {
        KRSocketModule.sockets.delete(id);
        ModuleSupport.reply(callback, e);
      }
    };
    const progress = (e: SocketEvent): void => {
      if (KRSocketModule.sockets.get(id) === ws) {
        ModuleSupport.reply(callback, e);
      }
    };
    ws.on('open', () => progress({ event: 'progress', type: 'open' }));
    ws.on('message', (err: BusinessError, value: string | ArrayBuffer) => {
      if (typeof value === 'string') {
        progress({ event: 'progress', type: 'text', text: value });
      }
    });
    ws.on('close', (err: BusinessError, value: webSocket.CloseResult) => finish({ event: 'complete', code: value?.code ?? 1006, reason: value?.reason ?? '' }));
    ws.on('error', (err: BusinessError) => finish({ event: 'error', message: `${err.code} ${err.message}` }));
    ws.connect(a.url ?? '', { header: a.headers }).catch((err: BusinessError) => finish({ event: 'error', message: `${err.code} ${err.message}` }));
  }
}
