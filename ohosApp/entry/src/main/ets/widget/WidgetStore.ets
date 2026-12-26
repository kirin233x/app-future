import { fileIo as fs } from '@kit.CoreFileKit';
import { formBindingData } from '@kit.FormKit';

/** 小组件内容，字段含义见 docs/modules/bridge.md 的 KRWidgetModule */
export interface WidgetContent {
  id?: string;
  title?: string;
  value?: string;
  unit?: string;
  progress?: number;
  progressText?: string;
  status?: string;
  footer?: string;
  hint?: string;
  link?: string;
}

/**
 * App 和卡片共用的存储。卡片在系统单独拉起的进程里，只能用文件交换数据：
 * widgets/<组件名>.json 是内容，widgets/forms/<组件名>@<卡片 id> 是桌面上已添加的卡片（空文件，一张一个，两边同时写也不冲突）。
 */
export class WidgetStore {
  static save(filesDir: string, name: string, content: WidgetContent): void {
    WidgetStore.write(`${WidgetStore.dir(filesDir)}/${name}.json`, JSON.stringify(content));
  }

  /** 没有保存过时返回空内容，卡片显示默认提示 */
  static data(filesDir: string, name: string): formBindingData.FormBindingData {
    try {
      return formBindingData.createFormBindingData(fs.readTextSync(`${WidgetStore.dir(filesDir)}/${name}.json`));
    } catch (e) {
      return formBindingData.createFormBindingData('{}');
    }
  }

  static addForm(filesDir: string, name: string, formId: string): void {
    WidgetStore.write(`${WidgetStore.formsDir(filesDir)}/${name}@${formId}`, '');
  }

  static removeForm(filesDir: string, formId: string): void {
    const dir = WidgetStore.formsDir(filesDir);
    fs.listFileSync(dir).filter((f: string) => f.endsWith(`@${formId}`)).forEach((f: string) => fs.unlinkSync(`${dir}/${f}`));
  }

  static forms(filesDir: string, name: string): string[] {
    return fs.listFileSync(WidgetStore.formsDir(filesDir))
      .filter((f: string) => f.startsWith(`${name}@`))
      .map((f: string) => f.substring(name.length + 1));
  }

  private static write(path: string, text: string): void {
    const file = fs.openSync(path, fs.OpenMode.READ_WRITE | fs.OpenMode.CREATE | fs.OpenMode.TRUNC);
    try {
      fs.writeSync(file.fd, text);
    } finally {
      fs.closeSync(file);
    }
  }

  private static dir(filesDir: string): string {
    return WidgetStore.ensure(`${filesDir}/widgets`);
  }

  private static formsDir(filesDir: string): string {
    return WidgetStore.ensure(`${WidgetStore.dir(filesDir)}/forms`);
  }

  private static ensure(dir: string): string {
    if (!fs.accessSync(dir)) {
      fs.mkdirSync(dir);
    }
    return dir;
  }
}
