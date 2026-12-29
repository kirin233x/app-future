import { fileIo, fileUri } from '@kit.CoreFileKit';
import { hilog } from '@kit.PerformanceAnalysisKit';
import { AppGlobal } from '../../AppGlobal';

type Address = () => Promise<ResourceStr>;

/**
 * 把一个文件交给 3D 引擎。引擎对地址写法的要求在不同系统版本上不一样（真机上报过 `file://` 读图失败），
 * 所以逐个试，成功的那种记下来，同类文件下次先用它。日志：`scene3d address`。
 */
export class SceneFiles {
  /** 类型（模型 / 图片，安装包 / 本地）→ 上次成功的是第几种 */
  private static worked: Map<string, number> = new Map();

  /**
   * @param path `/` 开头是本地文件，其余在安装包的 rawfile 里
   * @param open 用这个地址打开，打不开要抛异常。全都打不开时，抛出的异常里有每一种的原因
   */
  static async open<T>(path: string, open: (address: ResourceStr) => Promise<T>): Promise<T> {
    const local = path.startsWith('/');
    const kind = `${local ? 'local' : 'raw'}${path.substring(path.lastIndexOf('.'))}`;
    const addresses: Address[] = local ? [
      async (): Promise<ResourceStr> => path,
      async (): Promise<ResourceStr> => fileUri.getUriFromPath(path),
      async (): Promise<ResourceStr> => `file://${path}`,
    ] : [
      // 真机上确认能用的是这一种；$rawfile 读图会失败，读模型会得到空场景
      async (): Promise<ResourceStr> => `OhosRawFile://${path}`,
      async (): Promise<ResourceStr> => $rawfile(path),
      async (): Promise<ResourceStr> => await SceneFiles.copy(path),
      async (): Promise<ResourceStr> => `file://${await SceneFiles.copy(path)}`,
    ];
    const order: number[] = addresses.map((_: Address, i: number) => i);
    const last = SceneFiles.worked.get(kind);
    if (last !== undefined) {
      order.splice(last, 1);
      order.unshift(last);
    }
    let reasons = '';
    for (const i of order) {
      try {
        const result = await open(await addresses[i]());
        if (!result) {
          throw new Error('引擎没有返回结果');
        }
        if (last !== i) {
          SceneFiles.worked.set(kind, i);
          hilog.info(0x30, 'CarAI', 'scene3d address %{public}s: form %{public}d works', kind, i);
        }
        return result;
      } catch (e) {
        reasons += ` [${i}] ${String(e)}`;
      }
    }
    throw new Error(`${path} 读不出来：${reasons}`);
  }

  /** 安装包里的文件复制到缓存目录，返回绝对路径 */
  private static async copy(path: string): Promise<string> {
    const bytes = await AppGlobal.context!.resourceManager.getRawFileContent(path);
    const dir = `${AppGlobal.cacheDir}/scene3d/raw`;
    if (!fileIo.accessSync(dir)) {
      fileIo.mkdirSync(dir, true);
    }
    const target = `${dir}/${path.split('/').join('_')}`;
    const file = fileIo.openSync(target, fileIo.OpenMode.CREATE | fileIo.OpenMode.WRITE_ONLY | fileIo.OpenMode.TRUNC);
    try {
      fileIo.writeSync(file.fd, bytes.buffer.slice(bytes.byteOffset, bytes.byteOffset + bytes.byteLength));
    } finally {
      fileIo.closeSync(file);
    }
    return target;
  }
}
