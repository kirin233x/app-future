import { IKuiklyViewDelegate, KRRenderModuleExportCreator, KRRenderViewExportCreator } from '@kuikly-open/render';
import { KRKVModule } from './modules/KRKVModule';
import { KRHttpModule } from './modules/KRHttpModule';
import { KRFileModule } from './modules/KRFileModule';
import { KRTrackerModule } from './modules/KRTrackerModule';
import { KRPermissionModule } from './modules/KRPermissionModule';
import { KRLocationModule } from './modules/KRLocationModule';
import { KRCryptoModule } from './modules/KRCryptoModule';
import { KRSystemModule } from './modules/KRSystemModule';
import { KRMediaModule } from './modules/KRMediaModule';
import { KRBiometricModule } from './modules/KRBiometricModule';
import { KRAppWebView } from './views/KRAppWebView';

/** 注册自定义 View / Module。Module 名必须与共享层 Module.moduleName() 一致 */
export class KuiklyViewDelegate extends IKuiklyViewDelegate {
  /** 字号由共享层 AppFonts 统一缩放（含上限）；渲染层再乘一次系统倍率会放大两遍 */
  fontSizeScaleFollowSystem(): boolean {
    return false;
  }

  getCustomRenderViewCreatorRegisterMap(): Map<string, KRRenderViewExportCreator> {
    const map: Map<string, KRRenderViewExportCreator> = new Map();
    map.set(KRAppWebView.VIEW_NAME, () => new KRAppWebView());
    return map;
  }

  getCustomRenderModuleCreatorRegisterMap(): Map<string, KRRenderModuleExportCreator> {
    const map: Map<string, KRRenderModuleExportCreator> = new Map();
    map.set(KRKVModule.MODULE_NAME, () => new KRKVModule());
    map.set(KRHttpModule.MODULE_NAME, () => new KRHttpModule());
    map.set(KRFileModule.MODULE_NAME, () => new KRFileModule());
    map.set(KRTrackerModule.MODULE_NAME, () => new KRTrackerModule());
    map.set(KRPermissionModule.MODULE_NAME, () => new KRPermissionModule());
    map.set(KRLocationModule.MODULE_NAME, () => new KRLocationModule());
    map.set(KRCryptoModule.MODULE_NAME, () => new KRCryptoModule());
    map.set(KRSystemModule.MODULE_NAME, () => new KRSystemModule());
    map.set(KRMediaModule.MODULE_NAME, () => new KRMediaModule());
    map.set(KRBiometricModule.MODULE_NAME, () => new KRBiometricModule());
    return map;
  }
}
