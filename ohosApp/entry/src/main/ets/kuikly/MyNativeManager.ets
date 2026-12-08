import { KuiklyNativeManager } from '@kuikly-open/render';
import Napi from 'libentry.so';

class MyNativeManager extends KuiklyNativeManager {
  loadNative(): number {
    // 通过 NAPI 初始化 Kotlin 侧（libshared.so）
    return Napi.initKuikly();
  }
}

// 全局共用一个 KuiklyNativeManager
const globalNativeManager = new MyNativeManager();
export default globalNativeManager;
