import { KRAny, KuiklyRenderBaseModule, KuiklyRenderCallback } from '@kuikly-open/render';
import { userAuth } from '@kit.UserAuthenticationKit';
import { cryptoFramework } from '@kit.CryptoArchitectureKit';
import { BiometricPrompt } from './BiometricPrompt';
import { fail, ModuleSupport } from './ModuleSupport';

interface AuthArgs {
  reason?: string;
}

interface AvailabilityResult {
  ok: boolean;
  available: boolean;
  type: string;
  reason?: string;
}

interface OkResult {
  ok: boolean;
}

/**
 * 生物识别 Module（异步单次，UserAuthenticationKit 系统认证控件）。协议见 docs/modules/bridge.md。
 * 需要 module.json5 声明 ohos.permission.ACCESS_BIOMETRIC。
 */
export class KRBiometricModule extends KuiklyRenderBaseModule {
  static readonly MODULE_NAME = 'KRBiometricModule';

  syncMode(): boolean {
    return false;
  }

  call(method: string, params: KRAny, callback: KuiklyRenderCallback | null): KRAny {
    switch (method) {
      case 'availability':
        ModuleSupport.reply(callback, KRBiometricModule.availability());
        break;
      case 'authenticate':
        this.authenticate(ModuleSupport.parse<AuthArgs>(params).reason ?? '验证身份')
          .then((r: Object) => ModuleSupport.reply(callback, r))
          .catch((e: Error) => ModuleSupport.reply(callback, fail('error', e.message ?? '')));
        break;
      default:
        break;
    }
    return null;
  }

  private static availability(): AvailabilityResult {
    const face = BiometricPrompt.check(userAuth.UserAuthType.FACE, userAuth.AuthTrustLevel.ATL1);
    const finger = BiometricPrompt.check(userAuth.UserAuthType.FINGERPRINT, userAuth.AuthTrustLevel.ATL1);
    if (face === null || finger === null) {
      const r: AvailabilityResult = { ok: true, available: true, type: face === null ? 'face' : 'fingerprint' };
      return r;
    }
    // 有一种被锁就报 locked：业务对「没有录入」会放行，不能掩盖被锁
    const reason = face === 'locked' || finger === 'locked' ? 'locked'
      : (face === 'not_enrolled' || finger === 'not_enrolled' ? 'not_enrolled' : 'not_supported');
    const r: AvailabilityResult = { ok: true, available: false, type: 'none', reason: reason };
    return r;
  }

  private async authenticate(reason: string): Promise<Object> {
    const challenge = cryptoFramework.createRandom().generateRandomSync(32).data;
    const r = await BiometricPrompt.show(challenge, reason, userAuth.AuthTrustLevel.ATL1);
    const ok: OkResult = { ok: true };
    return r.code.length === 0 ? ok : fail(r.code, '验证未通过');
  }
}
