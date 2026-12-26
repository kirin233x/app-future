import { KRAny, KuiklyRenderBaseModule, KuiklyRenderCallback } from '@kuikly-open/render';
import { MMKV } from '@tencent/mmkv';

interface KVArgs {
  id?: string;
  key?: string;
  type?: string;
  value?: string;
  default?: string;
}

/**
 * 共享层 KeyValueStore 的原生实现（MMKV）。
 * 协议见 docs/modules/bridge.md（共享层实现 shared-core/.../bridge/ChannelServices.kt），三端必须保持一致：
 * 参数 JSON `{id, key, type, value, default}`，返回值一律为 string。
 * syncMode = true：运行在 Kuikly 线程，支持共享层的同步调用。
 */
export class KRKVModule extends KuiklyRenderBaseModule {
  static readonly MODULE_NAME = 'KRKVModule';

  syncMode(): boolean {
    return true;
  }

  call(method: string, params: KRAny, callback: KuiklyRenderCallback | null): KRAny {
    const args: KVArgs = typeof params === 'string' && params.length > 0 ? JSON.parse(params) as KVArgs : {};
    const kv = args.id ? MMKV.mmkvWithID(args.id) : MMKV.defaultMMKV();
    const key = args.key ?? '';
    switch (method) {
      case 'get':
        return this.get(kv, key, args.type ?? '', args.default ?? '');
      case 'put':
        this.put(kv, key, args.type ?? '', args.value ?? '');
        return '';
      case 'contains':
        return kv.containsKey(key) ? '1' : '0';
      case 'remove':
        kv.removeValueForKey(key);
        return '';
      case 'keys':
        return JSON.stringify(kv.allKeys() ?? []);
      case 'clear':
        kv.clearAll();
        return '';
      default:
        return null;
    }
  }

  private get(kv: MMKV, key: string, type: string, def: string): string {
    switch (type) {
      case 'string':
        return kv.decodeString(key, def) ?? def;
      case 'int':
        return String(kv.decodeInt32(key, Number(def) || 0));
      case 'long':
        return kv.decodeInt64(key, BigInt(def || '0'))?.toString() ?? def;
      case 'bool':
        return kv.decodeBool(key, def === '1') ? '1' : '0';
      case 'double':
        return String(kv.decodeDouble(key, Number(def) || 0));
      default:
        return def;
    }
  }

  private put(kv: MMKV, key: string, type: string, value: string): void {
    switch (type) {
      case 'string':
        kv.encodeString(key, value);
        break;
      case 'int':
        kv.encodeInt32(key, Number(value) || 0);
        break;
      case 'long':
        kv.encodeInt64(key, BigInt(value || '0'));
        break;
      case 'bool':
        kv.encodeBool(key, value === '1');
        break;
      case 'double':
        kv.encodeDouble(key, Number(value) || 0);
        break;
    }
  }
}
