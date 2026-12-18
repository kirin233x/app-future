import { KRAny, KuiklyRenderBaseModule, KuiklyRenderCallback } from '@kuikly-open/render';
import { window } from '@kit.ArkUI';
import { pasteboard } from '@kit.BasicServicesKit';
import { AppGlobal } from '../AppGlobal';
import { ModuleSupport } from './ModuleSupport';

interface SystemArgs {
  darkContent?: boolean;
  text?: string;
}

/** 系统能力 Module（异步，UI 线程）。协议见 shared-uikit/.../bridge/SystemBridge.kt */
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
      default:
        break;
    }
    return null;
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
