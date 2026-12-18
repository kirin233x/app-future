import { IKuiklyViewDelegate, KRRenderModuleExportCreator, KRRenderViewExportCreator } from '@kuikly-open/render';
import { KRKVModule } from './modules/KRKVModule';
import { KRHttpModule } from './modules/KRHttpModule';
import { KRFileModule } from './modules/KRFileModule';
import { KRTrackerModule } from './modules/KRTrackerModule';
import { KRPermissionModule } from './modules/KRPermissionModule';
import { KRLocationModule } from './modules/KRLocationModule';
import { KRCryptoModule } from './modules/KRCryptoModule';
import { KRSystemModule } from './modules/KRSystemModule';

/** 注册自定义 View / Module。Module 名必须与共享层 Module.moduleName() 一致 */
export class KuiklyViewDelegate extends IKuiklyViewDelegate {
  getCustomRenderViewCreatorRegisterMap(): Map<string, KRRenderViewExportCreator> {
    return new Map();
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
    return map;
  }
}
