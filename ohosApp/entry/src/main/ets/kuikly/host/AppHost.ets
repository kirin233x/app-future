import { KRAny, KuiklyRenderBaseModule, KuiklyRenderCallback, KRRenderModuleExportCreator } from '@kuikly-open/render';
import { common } from '@kit.AbilityKit';
import { hilog } from '@kit.PerformanceAnalysisKit';
import Napi from 'libentry.so';
import { KuiklyViewDelegate } from '../KuiklyViewDelegate';
import { runtimeConfig } from '../AppPageData';

/** 共享逻辑接口的结果：{ok:true, data} 或 {ok:false, code, message}（接口清单 docs/modules/native-api.md） */
export interface ApiResult {
  ok: boolean;
  data?: Object | null;
  code?: string;
  message?: string;
}

type ReplyHandler = (r: ApiResult) => void;

/**
 * 鸿蒙宿主通道 + 原生页面调用共享逻辑的入口（「逻辑跨端、页面原生」）。
 *
 * - EntryAbility.onCreate 里 `AppHost.start(context)`：初始化共享层运行时，此后 ArkUI 页面与 Kuikly 页面共用同一份
 *   登录态 / 环境 / 主题 / 埋点（Kotlin 侧见 shared-umbrella 的 AppHost）
 * - ArkUI 页面：`await AppHost.call('auth.login', {phone, code})`、`AppHost.subscribe('session', r => ...)`
 *
 * 通道：Kotlin → N-API（cpp/host_bridge.cpp）→ 这里的 onCall → 同名 KR*Module（与 Kuikly 页面同一批类）。
 * 只能在 UI 主线程调用。
 */
export class AppHost {
  private static creators: Map<string, KRRenderModuleExportCreator> = new Map();
  private static modules: Map<string, KuiklyRenderBaseModule> = new Map();
  private static handlers: Map<number, ReplyHandler> = new Map();
  private static once: Set<number> = new Set();
  private static subscriptions: Map<number, number> = new Map();
  private static nextId: number = 1;
  private static started: boolean = false;

  static start(context: common.UIAbilityContext): void {
    if (AppHost.started) {
      return;
    }
    AppHost.started = true;
    AppHost.creators = new KuiklyViewDelegate().getCustomRenderModuleCreatorRegisterMap();
    Napi.hostStart(JSON.stringify(runtimeConfig(context)), AppHost.onCall, AppHost.onReply);
  }

  /** 进程为什么被拉起：打开界面 normal，后台收到推送 push。只初始化用得到的部分，可以重复调用（docs/modules/startup.md） */
  static launch(reason: string): void {
    Napi.hostLaunch(reason);
  }

  static isStarted(): boolean {
    return AppHost.started;
  }

  /** 调用共享逻辑接口 */
  static call(api: string, params?: Object): Promise<ApiResult> {
    return new Promise<ApiResult>((resolve) => {
      const id = AppHost.nextId++;
      AppHost.handlers.set(id, resolve);
      AppHost.once.add(id);
      Napi.apiCall(api, JSON.stringify(params ?? {}), id);
    });
  }

  /** 订阅状态（立即推送当前值，之后每次变化推送）；返回订阅 ID，页面销毁时 cancel */
  static subscribe(topic: string, handler: ReplyHandler): number {
    const id = AppHost.nextId++;
    AppHost.handlers.set(id, handler);
    const subscriptionId: number = Napi.apiSubscribe(topic, id);
    AppHost.subscriptions.set(subscriptionId, id);
    return subscriptionId;
  }

  static cancel(subscriptionId: number): void {
    Napi.apiCancel(subscriptionId);
    const id = AppHost.subscriptions.get(subscriptionId);
    if (id !== undefined) {
      AppHost.handlers.delete(id);
      AppHost.subscriptions.delete(subscriptionId);
    }
  }

  /** Kotlin → 原生 Module。callbackId = 0 表示同步调用 / 只发不收 */
  private static onCall = (module: string, method: string, params: string, callbackId: number): string => {
    const m = AppHost.module(module);
    if (!m) {
      hilog.error(0x30, 'CarAIHost', 'module %{public}s not found', module);
      return '';
    }
    let callback: KuiklyRenderCallback | null = null;
    if (callbackId !== 0) {
      callback = (result: KRAny) => {
        Napi.hostCallback(callbackId, AppHost.toStr(result));
      };
    }
    return AppHost.toStr(m.call(method, params, callback));
  }

  /** Kotlin 的接口回复 / 订阅推送 */
  private static onReply = (requestId: number, json: string): void => {
    const handler = AppHost.handlers.get(requestId);
    if (!handler) {
      return;
    }
    if (AppHost.once.has(requestId)) {
      AppHost.once.delete(requestId);
      AppHost.handlers.delete(requestId);
    }
    let r: ApiResult = { ok: false, code: 'parse', message: json };
    try {
      r = JSON.parse(json) as ApiResult;
    } catch (e) {
      hilog.error(0x30, 'CarAIHost', 'bad reply %{public}s', json);
    }
    handler(r);
  }

  private static module(name: string): KuiklyRenderBaseModule | undefined {
    let m = AppHost.modules.get(name);
    if (!m) {
      const creator = AppHost.creators.get(name);
      if (!creator) {
        return undefined;
      }
      m = creator() as KuiklyRenderBaseModule;
      AppHost.modules.set(name, m);
    }
    return m;
  }

  private static toStr(v: KRAny): string {
    if (v === null || v === undefined) {
      return '';
    }
    return typeof v === 'string' ? v : JSON.stringify(v);
  }
}
