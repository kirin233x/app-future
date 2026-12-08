import { hapTasks } from '@ohos/hvigor-ohos-plugin';
import * as fs from 'fs';
import * as path from 'path';

export default {
  system: hapTasks,
  plugins: [checkKuiklyProduct()]
}

// 构建前检查 Kotlin 产物是否已拷贝（由仓库根目录 ohosApp/build_shared.sh 生成）
function checkKuiklyProduct(): HvigorPlugin {
  return {
    pluginId: 'checkKuiklyProductPlugin',
    apply(node: HvigorNode) {
      node.registerTask({
        name: 'check_kuikly_product',
        run: () => {
          const so = path.join(node.getNodePath(), 'libs', 'arm64-v8a', 'libshared.so');
          const header = path.join(node.getNodePath(), 'src', 'main', 'cpp', 'libshared_api.h');
          if (!fs.existsSync(so) || !fs.existsSync(header)) {
            throw new Error('缺少 Kotlin 产物 libshared.so / libshared_api.h。请先在仓库根目录执行 ./ohosApp/build_shared.sh（Windows 见 README）');
          }
        },
        postDependencies: ['default@PreBuild']
      })
    }
  }
}
