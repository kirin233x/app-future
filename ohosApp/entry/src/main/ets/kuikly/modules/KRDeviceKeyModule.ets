import { KRAny, KuiklyRenderBaseModule, KuiklyRenderCallback } from '@kuikly-open/render';
import { huks } from '@kit.UniversalKeystoreKit';
import { userAuth } from '@kit.UserAuthenticationKit';
import { util } from '@kit.ArkTS';
import { BusinessError } from '@kit.BasicServicesKit';
import { BiometricPrompt } from './BiometricPrompt';
import { fail, ModuleSupport } from './ModuleSupport';

interface KeyArgs {
  alias?: string;
  data?: string;
  reason?: string;
}

interface CreateResult {
  ok: boolean;
  publicKey: string;
}

interface SignResult {
  ok: boolean;
  signature: string;
}

/** 设备密钥 Module（异步单次）。协议见 docs/modules/bridge.md。私钥在 HUKS 里，每次签名都要当场验证指纹 / 面容 */
export class KRDeviceKeyModule extends KuiklyRenderBaseModule {
  static readonly MODULE_NAME = 'KRDeviceKeyModule';
  /** HUKS 要求的最低认证等级 */
  private static readonly LEVEL = userAuth.AuthTrustLevel.ATL1;
  private static readonly SIGN: huks.HuksParam[] = [
    { tag: huks.HuksTag.HUKS_TAG_ALGORITHM, value: huks.HuksKeyAlg.HUKS_ALG_ECC },
    { tag: huks.HuksTag.HUKS_TAG_KEY_SIZE, value: huks.HuksKeySize.HUKS_ECC_KEY_SIZE_256 },
    { tag: huks.HuksTag.HUKS_TAG_PURPOSE, value: huks.HuksKeyPurpose.HUKS_KEY_PURPOSE_SIGN },
    { tag: huks.HuksTag.HUKS_TAG_DIGEST, value: huks.HuksKeyDigest.HUKS_DIGEST_SHA256 },
  ];

  syncMode(): boolean {
    return false;
  }

  call(method: string, params: KRAny, callback: KuiklyRenderCallback | null): KRAny {
    const a = ModuleSupport.parse<KeyArgs>(params);
    const alias = a.alias ?? '';
    if (method === 'remove') {
      huks.deleteKeyItem(alias, {}).catch(() => {});
      return null;
    }
    if (method !== 'create' && method !== 'sign') {
      return null;
    }
    const work = method === 'create' ? this.create(alias) : this.sign(alias, a.data ?? '', a.reason ?? '');
    work.then((r: Object) => ModuleSupport.reply(callback, r))
      .catch((e: BusinessError) => ModuleSupport.reply(callback, fail(KRDeviceKeyModule.codeOf(e.code), e.message ?? '')));
    return null;
  }

  private async create(alias: string): Promise<Object> {
    if (BiometricPrompt.types(KRDeviceKeyModule.LEVEL).length === 0) {
      return fail('not_available', '没有录入指纹或面容');
    }
    const auth: huks.HuksParam[] = [
      {
        tag: huks.HuksTag.HUKS_TAG_USER_AUTH_TYPE,
        value: huks.HuksUserAuthType.HUKS_USER_AUTH_TYPE_FINGERPRINT | huks.HuksUserAuthType.HUKS_USER_AUTH_TYPE_FACE,
      },
      // 新录入指纹或面容后密钥作废
      { tag: huks.HuksTag.HUKS_TAG_KEY_AUTH_ACCESS_TYPE, value: huks.HuksAuthAccessType.HUKS_AUTH_ACCESS_INVALID_NEW_BIO_ENROLL },
      { tag: huks.HuksTag.HUKS_TAG_CHALLENGE_TYPE, value: huks.HuksChallengeType.HUKS_CHALLENGE_TYPE_NORMAL },
    ];
    await huks.generateKeyItem(alias, { properties: KRDeviceKeyModule.SIGN.concat(auth) });
    const exported = await huks.exportKeyItem(alias, {});
    const r: CreateResult = { ok: true, publicKey: new util.Base64Helper().encodeToStringSync(exported.outData as Uint8Array) };
    return r;
  }

  /** HUKS 给出随机数 → 用它弹出验证 → 把验证结果的凭证交回 HUKS 才能签名 */
  private async sign(alias: string, data: string, reason: string): Promise<Object> {
    const session = await huks.initSession(alias, { properties: KRDeviceKeyModule.SIGN });
    const prompt = await BiometricPrompt.show(session.challenge as Uint8Array, reason, KRDeviceKeyModule.LEVEL);
    if (prompt.code.length > 0) {
      huks.abortSession(session.handle, { properties: KRDeviceKeyModule.SIGN }).catch(() => {});
      return fail(prompt.code, '验证未通过');
    }
    const options: huks.HuksOptions = { properties: KRDeviceKeyModule.SIGN, inData: new util.TextEncoder().encodeInto(data) };
    const signed = await huks.finishSession(session.handle, options, prompt.token);
    const r: SignResult = { ok: true, signature: new util.Base64Helper().encodeToStringSync(signed.outData as Uint8Array) };
    return r;
  }

  private static codeOf(code: number): string {
    const lost = [
      huks.HuksExceptionErrCode.HUKS_ERR_CODE_ITEM_NOT_EXIST,
      huks.HuksExceptionErrCode.HUKS_ERR_CODE_KEY_AUTH_PERMANENTLY_INVALIDATED,
    ];
    return lost.includes(code) ? 'key_lost' : 'error';
  }
}
