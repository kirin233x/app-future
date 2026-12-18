import { KRAny, KuiklyRenderBaseModule, KuiklyRenderCallback } from '@kuikly-open/render';
import { window } from '@kit.ArkUI';
import { pasteboard, BusinessError } from '@kit.BasicServicesKit';
import { bundleManager, common, Want } from '@kit.AbilityKit';
import { call } from '@kit.TelephonyKit';
import { systemShare } from '@kit.ShareKit';
import { uniformTypeDescriptor } from '@kit.ArkData';
import { vibrator } from '@kit.SensorServiceKit';
import { connection } from '@kit.NetworkKit';
import { hilog } from '@kit.PerformanceAnalysisKit';
import { KRRecord } from '@kuikly-open/render';
import router from '@ohos.router';
import { AppKRRouterAdapter } from '../AppKRRouterAdapter';
import { AppGlobal } from '../AppGlobal';
import { ModuleSupport } from './ModuleSupport';

interface SystemArgs {
  darkContent?: boolean;
  text?: string;
  page?: string;
  params?: Record<string, Object>;
  level?: string;
  tag?: string;
  message?: string;
  phone?: string;
  url?: string;
  title?: string;
  type?: string;
}

interface CanOpenResult {
  ok: boolean;
  can: boolean;
}

interface OpenedResult {
  ok: boolean;
  opened: boolean;
}

interface NetworkResult {
  ok: boolean;
  type: string;
}

/**
 * 系统能力 Module（异步，UI 线程）。协议见 docs/modules/bridge.md，共享层实现在 shared-core 的 bridge/ChannelServices.kt。
 * openPage / closePage / log 供宿主通道（原生页面 + 共享逻辑，没有 Kuikly 页面时）使用。
 * canOpenUrl / openUrl / networkType 单次回调；dial / share / vibrate 只发不收。
 */
export class KRSystemModule extends KuiklyRenderBaseModule {
  static readonly MODULE_NAME = 'KRSystemModule';

  syncMode(): boolean {
    return false;
  }

  call(method: string, params: KRAny, callback: KuiklyRenderCallback | null): KRAny {
    const a = ModuleSupport.parse<SystemArgs>(params);
    switch (method) {
      case 'setStatusBarStyle':
        this.setStatusBar(a.darkContent !== false);
        break;
      case 'openAppSettings':
        AppGlobal.openAppSettings();
        break;
      case 'copyToClipboard':
        pasteboard.getSystemPasteboard().setData(pasteboard.createData(pasteboard.MIMETYPE_TEXT_PLAIN, a.text ?? ''))
          .catch(() => {});
        break;
      case 'openPage': {
        const ctx = AppGlobal.context;
        if (ctx && a.page) {
          const data: KRRecord = {};
          const p = a.params ?? {};
          Object.keys(p).forEach((k) => {
            data[k] = p[k];
          });
          new AppKRRouterAdapter().openPage(ctx, a.page, data);
        }
        break;
      }
      case 'closePage':
        router.back();
        break;
      case 'log':
        this.log(a.level ?? 'info', a.tag ?? 'CarAI', a.message ?? '');
        break;
      case 'dial':
        call.makeCall(a.phone ?? '').catch(() => {});
        break;
      case 'share':
        this.share(a.text ?? '', a.url ?? '', a.title ?? '');
        break;
      case 'vibrate':
        this.vibrate(a.type ?? 'light');
        break;
      case 'canOpenUrl': {
        const r: CanOpenResult = { ok: true, can: KRSystemModule.canOpen(a.url ?? '') };
        ModuleSupport.reply(callback, r);
        break;
      }
      case 'openUrl':
        this.openUrl(a.url ?? '', callback);
        break;
      case 'networkType': {
        const r: NetworkResult = { ok: true, type: KRSystemModule.networkType() };
        ModuleSupport.reply(callback, r);
        break;
      }
      default:
        break;
    }
    return null;
  }

  /** scheme 需要在 module.json5 的 querySchemes 声明；http(s) 恒可打开 */
  private static canOpen(url: string): boolean {
    if (url.length === 0) {
      return false;
    }
    if (url.startsWith('http://') || url.startsWith('https://')) {
      return true;
    }
    try {
      return bundleManager.canOpenLink(url);
    } catch (e) {
      return false;
    }
  }

  private openUrl(url: string, callback: KuiklyRenderCallback | null): void {
    const ctx = AppGlobal.context;
    if (!ctx || url.length === 0) {
      const r: OpenedResult = { ok: true, opened: false };
      ModuleSupport.reply(callback, r);
      return;
    }
    const done = (opened: boolean) => {
      const r: OpenedResult = { ok: true, opened: opened };
      ModuleSupport.reply(callback, r);
    };
    if (url.startsWith('http://') || url.startsWith('https://')) {
      // 网页：交给系统浏览器
      const want: Want = { action: 'ohos.want.action.viewData', entities: ['entity.system.browsable'], uri: url };
      ctx.startAbility(want).then(() => done(true)).catch(() => done(false));
      return;
    }
    ctx.openLink(url, { appLinkingOnly: false }).then(() => done(true)).catch((e: BusinessError) => {
      hilog.warn(0x30, 'CarAI', 'openLink failed %{public}d', e.code);
      done(false);
    });
  }

  private share(text: string, url: string, title: string): void {
    const ctx = AppGlobal.context;
    if (!ctx) {
      return;
    }
    const content = url.length > 0 ? `${text}\n${url}` : text;
    const record: systemShare.SharedRecord = {
      utd: uniformTypeDescriptor.UniformDataType.PLAIN_TEXT,
      content: content,
      title: title.length > 0 ? title : undefined,
    };
    const data = new systemShare.SharedData(record);
    new systemShare.ShareController(data).show(ctx as common.UIAbilityContext, {
      previewMode: systemShare.SharePreviewMode.DEFAULT,
      selectionMode: systemShare.SelectionMode.SINGLE,
    }).catch(() => {});
  }

  private vibrate(type: string): void {
    let duration = 20;
    switch (type) {
      case 'selection':
        duration = 10;
        break;
      case 'medium':
        duration = 35;
        break;
      case 'heavy':
      case 'success':
        duration = 60;
        break;
      case 'warning':
      case 'error':
        duration = 120;
        break;
      default:
        break;
    }
    const effect: vibrator.VibrateTime = { type: 'time', duration: duration };
    const attr: vibrator.VibrateAttribute = { id: 0, usage: 'touch' };
    vibrator.startVibration(effect, attr).catch(() => {});
  }

  private static networkType(): string {
    try {
      const net = connection.getDefaultNetSync();
      if (!net || net.netId === 0) {
        return 'none';
      }
      const caps = connection.getNetCapabilitiesSync(net);
      const types = caps.bearerTypes;
      if (types.includes(connection.NetBearType.BEARER_WIFI)) {
        return 'wifi';
      }
      if (types.includes(connection.NetBearType.BEARER_CELLULAR)) {
        return 'cellular';
      }
      if (types.includes(connection.NetBearType.BEARER_ETHERNET)) {
        return 'ethernet';
      }
      return 'unknown';
    } catch (e) {
      return 'unknown';
    }
  }

  private log(level: string, tag: string, message: string): void {
    const fmt = '[%{public}s] %{public}s';
    switch (level) {
      case 'debug':
      case 'verbose':
        hilog.debug(0x30, 'CarAI', fmt, tag, message);
        break;
      case 'warn':
        hilog.warn(0x30, 'CarAI', fmt, tag, message);
        break;
      case 'error':
        hilog.error(0x30, 'CarAI', fmt, tag, message);
        break;
      default:
        hilog.info(0x30, 'CarAI', fmt, tag, message);
        break;
    }
  }

  private setStatusBar(darkContent: boolean): void {
    const ctx = AppGlobal.context;
    if (!ctx) {
      return;
    }
    window.getLastWindow(ctx).then((win: window.Window) => {
      const props: window.SystemBarProperties = {
        statusBarContentColor: darkContent ? '#FF000000' : '#FFFFFFFF',
        navigationBarContentColor: darkContent ? '#FF000000' : '#FFFFFFFF',
      };
      win.setWindowSystemBarProperties(props).catch(() => {});
    }).catch(() => {});
  }
}
