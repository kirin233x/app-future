import { IKRRouterAdapter, KRRecord } from '@kuikly-open/render';
import { common } from '@kit.AbilityKit';
import { NavCommand, PageStack } from './PageStack';

/** Kuikly 自带 RouterModule 的落地。业务不直接用它（统一走 Router），这里转给 PageStack，保证栈记录完整 */
export class AppKRRouterAdapter implements IKRRouterAdapter {
  openPage(context: common.UIAbilityContext, pageName: string, pageData: KRRecord): void {
    const command: NavCommand = { op: 'push', page: pageName, params: pageData as Record<string, Object> };
    PageStack.navigate(command);
  }

  closePage(context: common.UIAbilityContext): void {
    const command: NavCommand = { op: 'back' };
    PageStack.navigate(command);
  }
}
