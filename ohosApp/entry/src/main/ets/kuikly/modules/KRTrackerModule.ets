import { KRAny, KuiklyRenderBaseModule, KuiklyRenderCallback } from '@kuikly-open/render';
import { hilog } from '@kit.PerformanceAnalysisKit';
import { ModuleSupport } from './ModuleSupport';

interface TrackArgs {
  name?: string;
  type?: string;
  params?: Record<string, Object>;
  time?: number;
  userId?: string;
}

/**
 * 埋点出口：接入统计 SDK 时实现该接口，在 EntryAbility 里 `KRTrackerModule.adapter = new XxxAdapter()`。
 */
export interface TrackerAdapter {
  track(name: string, type: string, params: Record<string, Object>, timeMillis: number): void;
  setUserId(userId: string | null): void;
  setCommonParams(params: Record<string, Object>): void;
  flush(): void;
}

/** 默认实现：只打 hilog */
export class LogTrackerAdapter implements TrackerAdapter {
  track(name: string, type: string, params: Record<string, Object>, timeMillis: number): void {
    hilog.info(0x30, 'Tracker', '[%{public}s] %{public}s %{public}s', type, name, JSON.stringify(params));
  }

  setUserId(userId: string | null): void {
    hilog.info(0x30, 'Tracker', 'userId=%{public}s', userId ?? '');
  }

  setCommonParams(params: Record<string, Object>): void {
    hilog.info(0x30, 'Tracker', 'common=%{public}s', JSON.stringify(params));
  }

  flush(): void {
  }
}

/** 协议见 docs/modules/bridge.md（共享层实现 shared-core/.../bridge/ChannelServices.kt） */
export class KRTrackerModule extends KuiklyRenderBaseModule {
  static readonly MODULE_NAME = 'KRTrackerModule';
  static adapter: TrackerAdapter = new LogTrackerAdapter();

  syncMode(): boolean {
    return false;
  }

  call(method: string, params: KRAny, callback: KuiklyRenderCallback | null): KRAny {
    const a = ModuleSupport.parse<TrackArgs>(params);
    switch (method) {
      case 'track':
        KRTrackerModule.adapter.track(a.name ?? '', a.type ?? '', a.params ?? {}, a.time ?? 0);
        break;
      case 'setUserId':
        KRTrackerModule.adapter.setUserId(a.userId ? a.userId : null);
        break;
      case 'setCommonParams':
        KRTrackerModule.adapter.setCommonParams(a.params ?? {});
        break;
      case 'flush':
        KRTrackerModule.adapter.flush();
        break;
      default:
        break;
    }
    return null;
  }
}
