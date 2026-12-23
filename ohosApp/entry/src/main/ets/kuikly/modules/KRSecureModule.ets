import { KRAny, KuiklyRenderBaseModule, KuiklyRenderCallback } from '@kuikly-open/render';
import { asset } from '@kit.AssetStoreKit';
import { cryptoFramework } from '@kit.CryptoArchitectureKit';
import { util } from '@kit.ArkTS';
import { hilog } from '@kit.PerformanceAnalysisKit';
import { BusinessError } from '@kit.BasicServicesKit';
import { MMKV } from '@tencent/mmkv';
import { fail, ModuleSupport } from './ModuleSupport';

interface SecureArgs {
  key?: string;
  value?: string;
}

interface SecureResult {
  ok: boolean;
  value?: string;
}

/**
 * 安全存储 Module（同步）。协议见 docs/modules/bridge.md。
 * 关键资产存储单条最多 1024 字节，放不下一份登录态：资产里只存 AES-256 密钥，用它加密后的内容放 MMKV。
 */
export class KRSecureModule extends KuiklyRenderBaseModule {
  static readonly MODULE_NAME = 'KRSecureModule';
  private static readonly ALIAS = 'carai.secure.v1';
  private static readonly IV_SIZE = 12;
  private static readonly TAG_SIZE = 16;
  private base64 = new util.Base64Helper();

  syncMode(): boolean {
    return true;
  }

  call(method: string, params: KRAny, callback: KuiklyRenderCallback | null): KRAny {
    const a = ModuleSupport.parse<SecureArgs>(params);
    const kv = MMKV.mmkvWithID('app_secure');
    const key = a.key ?? '';
    const done: SecureResult = { ok: true };
    switch (method) {
      case 'get': {
        const raw = kv.decodeString(key, '') ?? '';
        if (raw.length === 0) {
          return JSON.stringify(fail('missing', ''));
        }
        try {
          const r: SecureResult = { ok: true, value: this.decrypt(raw) };
          return JSON.stringify(r);
        } catch (e) {
          // 密钥没了（资产被清理）：永远解不开，当作没有
          KRSecureModule.warn('decrypt', e as BusinessError);
          kv.removeValueForKey(key);
          return JSON.stringify(fail('missing', ''));
        }
      }
      case 'put':
        try {
          kv.encodeString(key, this.encrypt(a.value ?? ''));
          return JSON.stringify(done);
        } catch (e) {
          KRSecureModule.warn('encrypt', e as BusinessError);
          return JSON.stringify(fail('asset', (e as BusinessError).message ?? ''));
        }
      case 'remove':
        kv.removeValueForKey(key);
        return JSON.stringify(done);
      case 'clear':
        kv.clearAll();
        return JSON.stringify(done);
      default:
        return null;
    }
  }

  private static warn(step: string, e: BusinessError): void {
    hilog.warn(0x30, 'CarAI', 'secure %{public}s failed %{public}d', step, e.code ?? -1);
  }

  private encrypt(text: string): string {
    const iv = cryptoFramework.createRandom().generateRandomSync(KRSecureModule.IV_SIZE).data;
    const cipher = cryptoFramework.createCipher('AES256|GCM|NoPadding');
    cipher.initSync(cryptoFramework.CryptoMode.ENCRYPT_MODE, this.secretKey(), KRSecureModule.spec(iv, new Uint8Array(KRSecureModule.TAG_SIZE)));
    const body = cipher.updateSync({ data: new util.TextEncoder().encodeInto(text) }).data;
    const tag = cipher.doFinalSync(null).data;
    const out = new Uint8Array(iv.length + body.length + tag.length);
    out.set(iv, 0);
    out.set(body, iv.length);
    out.set(tag, iv.length + body.length);
    return this.base64.encodeToStringSync(out);
  }

  private decrypt(raw: string): string {
    const bytes = this.base64.decodeSync(raw);
    const iv = bytes.slice(0, KRSecureModule.IV_SIZE);
    const body = bytes.slice(KRSecureModule.IV_SIZE, bytes.length - KRSecureModule.TAG_SIZE);
    const tag = bytes.slice(bytes.length - KRSecureModule.TAG_SIZE);
    const cipher = cryptoFramework.createCipher('AES256|GCM|NoPadding');
    cipher.initSync(cryptoFramework.CryptoMode.DECRYPT_MODE, this.secretKey(), KRSecureModule.spec(iv, tag));
    const plain = cipher.updateSync({ data: body }).data;
    // 校验 tag，内容被改过会抛异常
    cipher.doFinalSync(null);
    return util.TextDecoder.create('utf-8').decodeToString(plain);
  }

  private static spec(iv: Uint8Array, tag: Uint8Array): cryptoFramework.GcmParamsSpec {
    return { algName: 'GcmParamsSpec', iv: { data: iv }, aad: { data: new Uint8Array(0) }, authTag: { data: tag } };
  }

  /** 取资产里的密钥，没有就生成。随应用卸载删除，不同步到其他设备 */
  private secretKey(): cryptoFramework.SymKey {
    const alias = new util.TextEncoder().encodeInto(KRSecureModule.ALIAS);
    let bytes: Uint8Array;
    try {
      const query: asset.AssetMap = new Map();
      query.set(asset.Tag.ALIAS, alias);
      query.set(asset.Tag.RETURN_TYPE, asset.ReturnType.ALL);
      bytes = asset.querySync(query)[0].get(asset.Tag.SECRET) as Uint8Array;
    } catch (e) {
      if ((e as BusinessError).code !== asset.ErrorCode.NOT_FOUND) {
        throw new Error((e as BusinessError).message);
      }
      bytes = cryptoFramework.createRandom().generateRandomSync(32).data;
      const attr: asset.AssetMap = new Map();
      attr.set(asset.Tag.ALIAS, alias);
      attr.set(asset.Tag.SECRET, bytes);
      attr.set(asset.Tag.ACCESSIBILITY, asset.Accessibility.DEVICE_FIRST_UNLOCKED);
      asset.addSync(attr);
    }
    return cryptoFramework.createSymKeyGenerator('AES256').convertKeySync({ data: bytes });
  }
}
