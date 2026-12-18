import { KRAny, KuiklyRenderBaseModule, KuiklyRenderCallback } from '@kuikly-open/render';
import { cryptoFramework } from '@kit.CryptoArchitectureKit';
import { BusinessError } from '@kit.BasicServicesKit';
import { util } from '@kit.ArkTS';
import { ModuleSupport } from './ModuleSupport';

interface CryptoArgs {
  mode?: string;
  key?: string;
  iv?: string;
  data?: string;
  spki?: string;
  size?: number;
}

interface CryptoResult {
  ok: boolean;
  data?: string;
  message?: string;
}

/**
 * 加解密 Module（cryptoFramework，同步）。协议见 docs/modules/bridge.md（共享层实现 shared-core/.../bridge/ChannelServices.kt）。
 * GCM：鸿蒙的 doFinal 单独返回 16 字节 authTag，这里拼成「密文 ‖ tag」与 Android / iOS 保持一致。
 */
export class KRCryptoModule extends KuiklyRenderBaseModule {
  static readonly MODULE_NAME = 'KRCryptoModule';
  private base64 = new util.Base64Helper();

  syncMode(): boolean {
    return true;
  }

  call(method: string, params: KRAny, callback: KuiklyRenderCallback | null): KRAny {
    const a = ModuleSupport.parse<CryptoArgs>(params);
    try {
      let out: Uint8Array;
      switch (method) {
        case 'aesEncrypt':
          out = this.aes(true, a);
          break;
        case 'aesDecrypt':
          out = this.aes(false, a);
          break;
        case 'rsaEncrypt':
          out = this.rsaEncrypt(a);
          break;
        case 'randomBytes':
          out = cryptoFramework.createRandom().generateRandomSync(a.size ?? 16).data;
          break;
        default:
          return null;
      }
      const r: CryptoResult = { ok: true, data: this.base64.encodeToStringSync(out) };
      return JSON.stringify(r);
    } catch (e) {
      const r: CryptoResult = { ok: false, message: (e as BusinessError).message ?? 'crypto error' };
      return JSON.stringify(r);
    }
  }

  private decode(s: string | undefined): Uint8Array {
    return this.base64.decodeSync(s ?? '');
  }

  private static concat(a: Uint8Array, b: Uint8Array): Uint8Array {
    const out = new Uint8Array(a.length + b.length);
    out.set(a, 0);
    out.set(b, a.length);
    return out;
  }

  private aes(encrypt: boolean, a: CryptoArgs): Uint8Array {
    const keyBytes = this.decode(a.key);
    const iv = this.decode(a.iv);
    const data = this.decode(a.data);
    const bits = keyBytes.length * 8;
    const key = cryptoFramework.createSymKeyGenerator(`AES${bits}`).convertKeySync({ data: keyBytes });
    const mode = encrypt ? cryptoFramework.CryptoMode.ENCRYPT_MODE : cryptoFramework.CryptoMode.DECRYPT_MODE;

    if (a.mode === 'cbc') {
      const cipher = cryptoFramework.createCipher(`AES${bits}|CBC|PKCS7`);
      const spec: cryptoFramework.IvParamsSpec = { algName: 'IvParamsSpec', iv: { data: iv } };
      cipher.initSync(mode, key, spec);
      return cipher.doFinalSync({ data: data }).data;
    }

    const cipher = cryptoFramework.createCipher(`AES${bits}|GCM|NoPadding`);
    if (encrypt) {
      const spec: cryptoFramework.GcmParamsSpec = {
        algName: 'GcmParamsSpec', iv: { data: iv }, aad: { data: new Uint8Array(0) }, authTag: { data: new Uint8Array(16) },
      };
      cipher.initSync(mode, key, spec);
      const ct = cipher.updateSync({ data: data }).data;
      const tag = cipher.doFinalSync(null).data;
      return KRCryptoModule.concat(ct, tag);
    }
    if (data.length < 16) {
      throw new Error('密文长度不足');
    }
    const spec: cryptoFramework.GcmParamsSpec = {
      algName: 'GcmParamsSpec', iv: { data: iv }, aad: { data: new Uint8Array(0) },
      authTag: { data: data.subarray(data.length - 16) },
    };
    cipher.initSync(mode, key, spec);
    const plain = cipher.updateSync({ data: data.subarray(0, data.length - 16) }).data;
    const rest = cipher.doFinalSync(null);
    return rest && rest.data.length > 0 ? KRCryptoModule.concat(plain, rest.data) : plain;
  }

  /** RSA/ECB/PKCS1Padding，公钥为 X.509 SPKI DER；按常见长度尝试转换 */
  private rsaEncrypt(a: CryptoArgs): Uint8Array {
    const spki = this.decode(a.spki);
    let pubKey: cryptoFramework.PubKey | null = null;
    const sizes = ['RSA2048', 'RSA1024', 'RSA3072', 'RSA4096'];
    for (let i = 0; i < sizes.length && !pubKey; i++) {
      try {
        pubKey = cryptoFramework.createAsyKeyGenerator(sizes[i]).convertKeySync({ data: spki }, null).pubKey;
      } catch (e) {
        pubKey = null;
      }
    }
    if (!pubKey) {
      throw new Error('公钥无效');
    }
    const cipher = cryptoFramework.createCipher('RSA|PKCS1');
    cipher.initSync(cryptoFramework.CryptoMode.ENCRYPT_MODE, pubKey, null);
    return cipher.doFinalSync({ data: this.decode(a.data) }).data;
  }
}
