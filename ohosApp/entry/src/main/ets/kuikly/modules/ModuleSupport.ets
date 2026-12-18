import { KRAny, KuiklyRenderCallback } from '@kuikly-open/render';

/** 原生 Module 公共工具：参数是 Kotlin 传来的 JSON 字符串；回调统一回传 JSON 字符串（与 Android / iOS 一致） */
export class ModuleSupport {
  static parse<T>(params: KRAny): T {
    if (typeof params === 'string' && params.length > 0) {
      return JSON.parse(params) as T;
    }
    return JSON.parse('{}') as T;
  }

  static reply(callback: KuiklyRenderCallback | null, data: Object): void {
    if (callback) {
      callback(JSON.stringify(data));
    }
  }
}

/** 异步结果 {ok, code?, message?, ...} */
export interface FailResult {
  ok: boolean;
  code: string;
  message: string;
}

export function fail(code: string, message: string): FailResult {
  const r: FailResult = { ok: false, code: code, message: message };
  return r;
}
