import { common, Want } from '@kit.AbilityKit';

/**
 * 进程级上下文：EntryAbility.onCreate 里设置，原生 Module 读取（沙盒路径、startAbility 等）。
 */
export class AppGlobal {
  static context: common.UIAbilityContext | null = null;
  static cacheDir: string = '';
  static filesDir: string = '';

  static init(context: common.UIAbilityContext): void {
    AppGlobal.context = context;
    AppGlobal.cacheDir = context.cacheDir;
    AppGlobal.filesDir = context.filesDir;
  }

  /** 打开本应用的系统设置页 */
  static openAppSettings(): void {
    const ctx = AppGlobal.context;
    if (!ctx) {
      return;
    }
    const want: Want = {
      bundleName: 'com.huawei.hmos.settings',
      abilityName: 'com.huawei.hmos.settings.MainAbility',
      uri: 'application_info_entry',
      parameters: { 'pushParams': ctx.abilityInfo.bundleName } as Record<string, Object>
    };
    ctx.startAbility(want).catch(() => {});
  }
}
