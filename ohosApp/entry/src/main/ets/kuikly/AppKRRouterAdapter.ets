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
    // 共享层 RouteParams.REPLACE：用新页面替换当前页（登录 / 协议页完成后回到目标页）
    const replace = `${pageData['_replace'] ?? ''}` === '1';
    if (pageName.startsWith('native/')) {
      this.openNative(pageName.substring('native/'.length), pageData, replace);
      return;
    }
    this.go({ url: 'pages/Index', params: { pageName, pageData } }, replace);
  }

  private openNative(name: string, pageData: KRRecord, replace: boolean): void {
    if (name === 'app_settings') {
      AppGlobal.openAppSettings();
      if (replace) {
        router.back();
      }
      return;
    }
    this.go({ url: 'pages/NativeDemo', params: { name: name, pageData: JSON.stringify(pageData) } }, replace);
  }

  private go(options: router.RouterOptions, replace: boolean): void {
    if (replace) {
      router.replaceUrl(options);
    } else {
      router.pushUrl(options);
    }
  }

  closePage(context: common.UIAbilityContext): void {
    router.back();
  }
}
