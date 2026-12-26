import { userAuth } from '@kit.UserAuthenticationKit';
import { BusinessError } from '@kit.BasicServicesKit';

/** [code] 为空表示通过，否则是 cancelled / failed / locked / not_available / error；[token] 通过时给 HUKS 用 */
export interface PromptResult {
  code: string;
  token: Uint8Array;
}

/** 系统的指纹 / 面容验证弹窗，生物识别和设备密钥两个 Module 共用 */
export class BiometricPrompt {
  /** 返回 null 表示可用，否则是不可用原因：not_enrolled / locked / not_supported */
  static check(type: userAuth.UserAuthType, level: userAuth.AuthTrustLevel): string | null {
    try {
      userAuth.getAvailableStatus(type, level);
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

  static types(level: userAuth.AuthTrustLevel): userAuth.UserAuthType[] {
    return [userAuth.UserAuthType.FACE, userAuth.UserAuthType.FINGERPRINT]
      .filter((t: userAuth.UserAuthType) => BiometricPrompt.check(t, level) === null);
  }

  static show(challenge: Uint8Array, reason: string, level: userAuth.AuthTrustLevel): Promise<PromptResult> {
    const types = BiometricPrompt.types(level);
    if (types.length === 0) {
      return Promise.resolve(BiometricPrompt.result('not_available'));
    }
    return new Promise<PromptResult>((resolve) => {
      const authParam: userAuth.AuthParam = { challenge: challenge, authType: types, authTrustLevel: level };
      const widgetParam: userAuth.WidgetParam = { title: reason, navigationButtonText: '取消' };
      const instance = userAuth.getUserAuthInstance(authParam, widgetParam);
      instance.on('result', {
        onResult: (r: userAuth.UserAuthResult) => {
          resolve(BiometricPrompt.result(BiometricPrompt.codeOf(r.result), r.token));
        }
      });
      instance.start();
    });
  }

  private static result(code: string, token?: Uint8Array): PromptResult {
    const r: PromptResult = { code: code, token: token ?? new Uint8Array(0) };
    return r;
  }

  private static codeOf(result: number): string {
    switch (result) {
      case userAuth.UserAuthResultCode.SUCCESS:
        return '';
      case userAuth.UserAuthResultCode.CANCELED:
        return 'cancelled';
      case userAuth.UserAuthResultCode.FAIL:
        return 'failed';
      case userAuth.UserAuthResultCode.LOCKED:
        return 'locked';
      case userAuth.UserAuthResultCode.NOT_ENROLLED:
      case userAuth.UserAuthResultCode.TYPE_NOT_SUPPORT:
        return 'not_available';
      default:
        return 'error';
    }
  }
}
