import { IKuiklyViewDelegate, KRRenderModuleExportCreator, KRRenderViewExportCreator } from '@kuikly-open/render';
import { KRKVModule } from './modules/KRKVModule';
import { KRHttpModule } from './modules/KRHttpModule';
import { KRFilesModule } from './modules/KRFilesModule';
import { KRTrackerModule } from './modules/KRTrackerModule';
import { KRPermissionModule } from './modules/KRPermissionModule';
import { KRLocationModule } from './modules/KRLocationModule';
import { KRCryptoModule } from './modules/KRCryptoModule';
import { KRSystemModule } from './modules/KRSystemModule';
import { KRMediaModule } from './modules/KRMediaModule';
import { KRBiometricModule } from './modules/KRBiometricModule';
import { KRSecureModule } from './modules/KRSecureModule';
import { KRPushModule } from './modules/KRPushModule';
import { KRScanModule } from './modules/KRScanModule';
import { KRSocketModule } from './modules/KRSocketModule';
import { KRDatabaseModule } from './modules/KRDatabaseModule';
import { KRWidgetModule } from './modules/KRWidgetModule';
import { KRDeviceKeyModule } from './modules/KRDeviceKeyModule';
import { KRShareModule } from './modules/KRShareModule';
import { KRAudioModule } from './modules/KRAudioModule';
import { KRStorageModule } from './modules/KRStorageModule';
import { KRAppWebView } from './views/KRAppWebView';
import { KRLottieView } from './views/KRLottieView';
import { KRScene3DView } from './views/scene3d/KRScene3DView';

/** 注册自定义 View / Module。Module 名必须与共享层 Module.moduleName() 一致 */
export class KuiklyViewDelegate extends IKuiklyViewDelegate {
  /** 字号由共享层 AppFonts 统一缩放（含上限）；渲染层再乘一次系统倍率会放大两遍 */
  fontSizeScaleFollowSystem(): boolean {
    return false;
  }

  getCustomRenderViewCreatorRegisterMap(): Map<string, KRRenderViewExportCreator> {
    const map: Map<string, KRRenderViewExportCreator> = new Map();
    map.set(KRAppWebView.VIEW_NAME, () => new KRAppWebView());
    map.set(KRScene3DView.VIEW_NAME, () => new KRScene3DView());
    map.set(KRLottieView.VIEW_NAME, () => new KRLottieView());
    return map;
  }

  getCustomRenderModuleCreatorRegisterMap(): Map<string, KRRenderModuleExportCreator> {
    const map: Map<string, KRRenderModuleExportCreator> = new Map();
    map.set(KRKVModule.MODULE_NAME, () => new KRKVModule());
    map.set(KRHttpModule.MODULE_NAME, () => new KRHttpModule());
    map.set(KRFilesModule.MODULE_NAME, () => new KRFilesModule());
    map.set(KRTrackerModule.MODULE_NAME, () => new KRTrackerModule());
    map.set(KRPermissionModule.MODULE_NAME, () => new KRPermissionModule());
    map.set(KRLocationModule.MODULE_NAME, () => new KRLocationModule());
    map.set(KRCryptoModule.MODULE_NAME, () => new KRCryptoModule());
    map.set(KRSystemModule.MODULE_NAME, () => new KRSystemModule());
    map.set(KRMediaModule.MODULE_NAME, () => new KRMediaModule());
    map.set(KRBiometricModule.MODULE_NAME, () => new KRBiometricModule());
    map.set(KRSecureModule.MODULE_NAME, () => new KRSecureModule());
    map.set(KRPushModule.MODULE_NAME, () => new KRPushModule());
    map.set(KRScanModule.MODULE_NAME, () => new KRScanModule());
    map.set(KRSocketModule.MODULE_NAME, () => new KRSocketModule());
    map.set(KRDatabaseModule.MODULE_NAME, () => new KRDatabaseModule());
    map.set(KRWidgetModule.MODULE_NAME, () => new KRWidgetModule());
    map.set(KRDeviceKeyModule.MODULE_NAME, () => new KRDeviceKeyModule());
    map.set(KRShareModule.MODULE_NAME, () => new KRShareModule());
    map.set(KRAudioModule.MODULE_NAME, () => new KRAudioModule());
    map.set(KRStorageModule.MODULE_NAME, () => new KRStorageModule());
    return map;
  }
}
