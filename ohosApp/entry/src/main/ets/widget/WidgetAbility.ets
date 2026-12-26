import { formBindingData, FormExtensionAbility, formInfo } from '@kit.FormKit';
import { Want } from '@kit.AbilityKit';
import { WidgetStore } from './WidgetStore';

/**
 * 服务卡片的入口，运行在系统单独拉起的进程里。不启动 App，也不加载共享层，只把 App 存好的内容交给卡片。
 * 新的卡片：resources/base/profile/form_config.json 加一项，这里不用改。
 */
export default class WidgetAbility extends FormExtensionAbility {
  onAddForm(want: Want): formBindingData.FormBindingData {
    const formId = want.parameters?.[formInfo.FormParam.IDENTITY_KEY] as string;
    const name = want.parameters?.[formInfo.FormParam.NAME_KEY] as string;
    WidgetStore.addForm(this.context.filesDir, name, formId);
    return WidgetStore.data(this.context.filesDir, name);
  }

  onRemoveForm(formId: string): void {
    WidgetStore.removeForm(this.context.filesDir, formId);
  }
}
