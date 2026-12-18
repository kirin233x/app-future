import { IKRRouterAdapter, KRRecord } from '@kuikly-open/render';
import router from '@ohos.router';
import { common } from '@kit.AbilityKit';
import { AppGlobal } from './AppGlobal';

/**
 * 路由落地：`native/` 前缀打开 ArkUI 原生页面（与共享层 core 的 NativePages 对应），其余打开 Kuikly 容器页。
 * 新增原生页面：在 resources/base/profile/main_pages.json 登记，再在 openNative 里加分支。
 */
export class AppKRRouterAdapter implements IKRRouterAdapter {
  openPage(context: common.UIAbilityContext, pageName: string, pageData: KRRecord): void {
    if (pageName.startsWith('native/')) {
      this.openNative(pageName.substring('native/'.length), pageData);
      return;
    }
    router.pushUrl({ url: 'pages/Index', params: { pageName, pageData } });
  }

  private openNative(name: string, pageData: KRRecord): void {
    if (name === 'app_settings') {
      AppGlobal.openAppSettings();
      return;
    }
    router.pushUrl({ url: 'pages/NativeDemo', params: { name: name, pageData: JSON.stringify(pageData) } });
  }

  closePage(context: common.UIAbilityContext): void {
    router.back();
  }
}
