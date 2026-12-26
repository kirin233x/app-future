import { KRAny, KuiklyRenderBaseModule, KuiklyRenderCallback } from '@kuikly-open/render';
import { formProvider } from '@kit.FormKit';
import { WidgetContent, WidgetStore } from '../../widget/WidgetStore';
import { AppGlobal } from '../AppGlobal';
import { ModuleSupport } from './ModuleSupport';

/** 桌面小组件 Module（只发不收）：保存内容，并刷新桌面上已添加的卡片。协议见 docs/modules/bridge.md */
export class KRWidgetModule extends KuiklyRenderBaseModule {
  static readonly MODULE_NAME = 'KRWidgetModule';

  syncMode(): boolean {
    return false;
  }

  call(method: string, params: KRAny, callback: KuiklyRenderCallback | null): KRAny {
    if (method !== 'update') {
      return null;
    }
    const content = ModuleSupport.parse<WidgetContent>(params);
    const name = content.id ?? '';
    WidgetStore.save(AppGlobal.filesDir, name, content);
    const data = WidgetStore.data(AppGlobal.filesDir, name);
    WidgetStore.forms(AppGlobal.filesDir, name).forEach((formId: string) => {
      formProvider.updateForm(formId, data).catch(() => {});
    });
    return null;
  }
}
