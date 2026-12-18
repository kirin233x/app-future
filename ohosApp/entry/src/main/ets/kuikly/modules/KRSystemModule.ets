import { KRAny, KuiklyRenderBaseModule, KuiklyRenderCallback } from '@kuikly-open/render';
import { window } from '@kit.ArkUI';
import { pasteboard } from '@kit.BasicServicesKit';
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
}

/**
 * 系统能力 Module（异步，UI 线程）。协议见 docs/modules/bridge.md，共享层实现在 shared-core 的 bridge/ChannelServices.kt。
 * openPage / closePage / log 供宿主通道（原生页面 + 共享逻辑，没有 Kuikly 页面时）使用。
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
      default:
        break;
    }
    return null;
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
