import { KRAny, KuiklyRenderBaseModule, KuiklyRenderCallback } from '@kuikly-open/render';
import { geoLocationManager } from '@kit.LocationKit';
import { BusinessError } from '@kit.BasicServicesKit';
import { fail, ModuleSupport } from './ModuleSupport';

interface LocationArgs {
  accuracy?: string;
  timeoutMs?: number;
  maxCacheAgeMs?: number;
}

interface LocationResult {
  ok: boolean;
  latitude: number;
  longitude: number;
  accuracy: number;
  altitude: number;
  speed: number;
  time: number;
}

/** 定位 Module（geoLocationManager，WGS84）。协议见 docs/modules/bridge.md（共享层实现 shared-core/.../bridge/ChannelServices.kt） */
export class KRLocationModule extends KuiklyRenderBaseModule {
  static readonly MODULE_NAME = 'KRLocationModule';

  syncMode(): boolean {
    return false;
  }

  call(method: string, params: KRAny, callback: KuiklyRenderCallback | null): KRAny {
    if (method === 'current') {
      this.current(ModuleSupport.parse<LocationArgs>(params), callback);
    }
    return null;
  }

  private static toResult(l: geoLocationManager.Location): LocationResult {
    const r: LocationResult = {
      ok: true, latitude: l.latitude, longitude: l.longitude, accuracy: l.accuracy,
      altitude: l.altitude, speed: l.speed, time: l.timeStamp,
    };
    return r;
  }

  private current(args: LocationArgs, callback: KuiklyRenderCallback | null): void {
    try {
      if (!geoLocationManager.isLocationEnabled()) {
        ModuleSupport.reply(callback, fail('disabled', '请打开系统定位开关'));
        return;
      }
      const maxAge = args.maxCacheAgeMs ?? 60000;
      if (maxAge > 0) {
        try {
          const last = geoLocationManager.getLastLocation();
          if (last && Date.now() - last.timeStamp <= maxAge) {
            ModuleSupport.reply(callback, KRLocationModule.toResult(last));
            return;
          }
        } catch (e) {
          // 无缓存位置，继续实时定位
        }
      }
      const request: geoLocationManager.CurrentLocationRequest = {
        priority: args.accuracy === 'high' ? geoLocationManager.LocationRequestPriority.ACCURACY
          : geoLocationManager.LocationRequestPriority.FIRST_FIX,
        scenario: geoLocationManager.LocationRequestScenario.UNSET,
        timeoutMs: args.timeoutMs ?? 10000,
      };
      geoLocationManager.getCurrentLocation(request).then((l: geoLocationManager.Location) => {
        ModuleSupport.reply(callback, KRLocationModule.toResult(l));
      }).catch((err: BusinessError) => {
        // 3301200：定位超时 / 失败；201：无权限
        const code = err.code === 201 ? 'denied' : (err.code === 3301200 ? 'timeout' : 'unavailable');
        ModuleSupport.reply(callback, fail(code, err.message));
      });
    } catch (e) {
      ModuleSupport.reply(callback, fail('unavailable', (e as BusinessError).message ?? '定位失败'));
    }
  }
}
