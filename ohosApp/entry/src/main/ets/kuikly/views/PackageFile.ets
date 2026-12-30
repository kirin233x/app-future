import { util } from '@kit.ArkTS';
import { fileIo } from '@kit.CoreFileKit';
import { AppGlobal } from '../AppGlobal';

/** 绝对路径从本地读，其余从安装包读 */
export async function readText(path: string): Promise<string> {
  if (path.startsWith('/')) {
    return await fileIo.readText(path);
  }
  try {
    const bytes = await AppGlobal.context!.resourceManager.getRawFileContent(path);
    return util.TextDecoder.create('utf-8').decodeToString(bytes);
  } catch (e) {
    throw new Error(`安装包里没有 ${path}，先运行 ohosApp/build_shared.sh 再打包。${String(e)}`);
  }
}
