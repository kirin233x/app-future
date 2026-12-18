import { KRAny, KuiklyRenderBaseModule, KuiklyRenderCallback } from '@kuikly-open/render';
import { abilityAccessCtrl, bundleManager, Permissions } from '@kit.AbilityKit';
import { notificationManager } from '@kit.NotificationKit';
import { BusinessError } from '@kit.BasicServicesKit';
import { MMKV } from '@tencent/mmkv';
import { AppGlobal } from '../AppGlobal';
import { ModuleSupport } from './ModuleSupport';

interface PermissionArgs {
  permission?: string;
}

interface StatusResult {
  ok: boolean;
  status: string;
}

/**
 * 权限 Module（abilityAccessCtrl）。协议见 docs/modules/bridge.md（共享层实现 shared-core/.../bridge/ChannelServices.kt）。
 * - 用到的权限要在 module.json5 的 requestPermissions 里声明（含 reason / usedScene）
 * - 相册：鸿蒙推荐用系统 Picker 免授权选图，这里直接返回 granted
 * - 用户拒绝后系统不再弹窗，视为 permanently_denied（需去设置页开启）
 */
export class KRPermissionModule extends KuiklyRenderBaseModule {
  static readonly MODULE_NAME = 'KRPermissionModule';
  private static readonly REQUESTED_PREFIX = 'kr_perm_requested_';

  syncMode(): boolean {
    return false;
  }

  call(method: string, params: KRAny, callback: KuiklyRenderCallback | null): KRAny {
    const p = ModuleSupport.parse<PermissionArgs>(params).permission ?? '';
    switch (method) {
      case 'status':
        this.reply(callback, this.status(p));
        break;
      case 'request':
        this.request(p, callback);
        break;
      case 'openSettings':
        AppGlobal.openAppSettings();
        break;
      default:
        break;
    }
    return null;
  }

  private reply(callback: KuiklyRenderCallback | null, status: string): void {
    const r: StatusResult = { ok: true, status: status };
    ModuleSupport.reply(callback, r);
  }

  private static systemPermissions(p: string): Permissions[] {
    switch (p) {
      case 'camera': return ['ohos.permission.CAMERA'];
      case 'microphone': return ['ohos.permission.MICROPHONE'];
      case 'location': return ['ohos.permission.APPROXIMATELY_LOCATION', 'ohos.permission.LOCATION'];
      default: return [];
    }
  }

  private static tokenId(): number {
    const info = bundleManager.getBundleInfoForSelfSync(bundleManager.BundleFlag.GET_BUNDLE_INFO_WITH_APPLICATION);
    return info.appInfo.accessTokenId;
  }

  private status(p: string): string {
    if (p === 'photos') {
      return 'granted';
    }
    if (p === 'notifications') {
      try {
        return notificationManager.isNotificationEnabledSync() ? 'granted' : this.deniedStatus(p);
      } catch (e) {
        return 'denied';
      }
    }
    const perms = KRPermissionModule.systemPermissions(p);
    if (perms.length === 0) {
      return 'denied';
    }
    const atManager = abilityAccessCtrl.createAtManager();
    const token = KRPermissionModule.tokenId();
    // 定位：模糊定位授权即视为已授权
    const granted = atManager.checkAccessTokenSync(token, perms[0]) === abilityAccessCtrl.GrantStatus.PERMISSION_GRANTED;
    return granted ? 'granted' : this.deniedStatus(p);
  }

  private deniedStatus(p: string): string {
    return MMKV.defaultMMKV().decodeBool(KRPermissionModule.REQUESTED_PREFIX + p, false) ? 'permanently_denied' : 'not_determined';
  }

  private request(p: string, callback: KuiklyRenderCallback | null): void {
    const current = this.status(p);
    const ctx = AppGlobal.context;
    if (current === 'granted' || !ctx) {
      this.reply(callback, current);
      return;
    }
    if (p === 'notifications') {
      MMKV.defaultMMKV().encodeBool(KRPermissionModule.REQUESTED_PREFIX + p, true);
      notificationManager.requestEnableNotification(ctx).then(() => {
        this.reply(callback, this.status(p));
      }).catch(() => {
        this.reply(callback, this.status(p));
      });
      return;
    }
    const perms = KRPermissionModule.systemPermissions(p);
    if (current === 'permanently_denied') {
      // 已拒绝过：拉起系统的二次授权弹窗（API 12+），失败再由业务引导去设置页
      abilityAccessCtrl.createAtManager().requestPermissionOnSetting(ctx, perms).then(() => {
        this.reply(callback, this.status(p));
      }).catch(() => {
        this.reply(callback, this.status(p));
      });
      return;
    }
    MMKV.defaultMMKV().encodeBool(KRPermissionModule.REQUESTED_PREFIX + p, true);
    abilityAccessCtrl.createAtManager().requestPermissionsFromUser(ctx, perms).then(() => {
      this.reply(callback, this.status(p));
    }).catch((err: BusinessError) => {
      this.reply(callback, this.status(p));
    });
  }
}
