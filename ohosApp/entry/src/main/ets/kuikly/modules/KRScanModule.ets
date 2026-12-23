import { KRAny, KuiklyRenderBaseModule, KuiklyRenderCallback } from '@kuikly-open/render';
import { scanBarcode, scanCore } from '@kit.ScanKit';
import { BusinessError } from '@kit.BasicServicesKit';
import { AppGlobal } from '../AppGlobal';
import { fail, ModuleSupport } from './ModuleSupport';

interface ScanOk {
  ok: boolean;
  text: string;
}

/** 扫码 Module（异步单次，统一扫码服务的系统扫码页，自带相册识码）。协议见 docs/modules/bridge.md */
export class KRScanModule extends KuiklyRenderBaseModule {
  static readonly MODULE_NAME = 'KRScanModule';
  private static readonly USER_CANCEL = 1000500002;

  syncMode(): boolean {
    return false;
  }

  call(method: string, params: KRAny, callback: KuiklyRenderCallback | null): KRAny {
    if (method !== 'scan') {
      return null;
    }
    const ctx = AppGlobal.context;
    if (!ctx) {
      ModuleSupport.reply(callback, fail('unavailable', '页面未就绪'));
      return null;
    }
    const options: scanBarcode.ScanOptions = { scanTypes: [scanCore.ScanType.ALL], enableMultiMode: false, enableAlbum: true };
    scanBarcode.startScanForResult(ctx, options).then((result: scanBarcode.ScanResult) => {
      const r: ScanOk = { ok: true, text: result.originalValue };
      ModuleSupport.reply(callback, r);
    }).catch((e: BusinessError) => {
      ModuleSupport.reply(callback, e.code === KRScanModule.USER_CANCEL ? fail('cancelled', '已取消') : fail('error', e.message ?? '扫码失败'));
    });
    return null;
  }
}
