import { KRAny, KuiklyRenderBaseModule, KuiklyRenderCallback } from '@kuikly-open/render';
import { userAuth } from '@kit.UserAuthenticationKit';
import { cryptoFramework } from '@kit.CryptoArchitectureKit';
import { BusinessError } from '@kit.BasicServicesKit';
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
        this.authenticate(ModuleSupport.parse<AuthArgs>(params).reason ?? '验证身份', callback);
        break;
      default:
        break;
    }
    return null;
  }

  /** 返回 null 表示可用，否则是不可用原因 */
  private static check(type: userAuth.UserAuthType): string | null {
    try {
      userAuth.getAvailableStatus(type, userAuth.AuthTrustLevel.ATL1);
      return null;
    } catch (e) {
      const code = (e as BusinessError).code;
      if (code === userAuth.UserAuthResultCode.NOT_ENROLLED) {
        return 'not_enrolled';
      }
      if (code === userAuth.UserAuthResultCode.LOCKED) {
        return 'locked';
      }
      return 'not_supported';
    }
  }

  private static availability(): AvailabilityResult {
    const face = KRBiometricModule.check(userAuth.UserAuthType.FACE);
    const finger = KRBiometricModule.check(userAuth.UserAuthType.FINGERPRINT);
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

  private authenticate(reason: string, callback: KuiklyRenderCallback | null): void {
    const types: userAuth.UserAuthType[] = [];
    if (KRBiometricModule.check(userAuth.UserAuthType.FACE) === null) {
      types.push(userAuth.UserAuthType.FACE);
    }
    if (KRBiometricModule.check(userAuth.UserAuthType.FINGERPRINT) === null) {
      types.push(userAuth.UserAuthType.FINGERPRINT);
    }
    if (types.length === 0) {
      ModuleSupport.reply(callback, fail('not_available', '设备未开启生物识别'));
      return;
    }
    try {
      const challenge = cryptoFramework.createRandom().generateRandomSync(32).data;
      const authParam: userAuth.AuthParam = { challenge: challenge, authType: types, authTrustLevel: userAuth.AuthTrustLevel.ATL1 };
      const widgetParam: userAuth.WidgetParam = { title: reason, navigationButtonText: '取消' };
      const instance = userAuth.getUserAuthInstance(authParam, widgetParam);
      let replied = false;
      instance.on('result', {
        onResult: (result: userAuth.UserAuthResult) => {
          if (replied) {
            return;
          }
          replied = true;
          if (result.result === userAuth.UserAuthResultCode.SUCCESS) {
            const ok: OkResult = { ok: true };
            ModuleSupport.reply(callback, ok);
            return;
          }
          let code = 'error';
          switch (result.result) {
            case userAuth.UserAuthResultCode.CANCELED:
              code = 'cancelled';
              break;
            case userAuth.UserAuthResultCode.FAIL:
              code = 'failed';
              break;
            case userAuth.UserAuthResultCode.LOCKED:
              code = 'locked';
              break;
            case userAuth.UserAuthResultCode.NOT_ENROLLED:
            case userAuth.UserAuthResultCode.TYPE_NOT_SUPPORT:
              code = 'not_available';
              break;
            default:
              break;
          }
          ModuleSupport.reply(callback, fail(code, `auth result ${result.result}`));
        }
      });
      instance.start();
    } catch (e) {
      ModuleSupport.reply(callback, fail('error', JSON.stringify(e)));
    }
  }
}
