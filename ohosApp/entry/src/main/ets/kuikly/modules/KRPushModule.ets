import { KRAny, KuiklyRenderBaseModule, KuiklyRenderCallback } from '@kuikly-open/render';
import { notificationManager } from '@kit.NotificationKit';
import { wantAgent, WantAgent, Want } from '@kit.AbilityKit';
import { pushService } from '@kit.PushKit';
import { BusinessError } from '@kit.BasicServicesKit';
import { hilog } from '@kit.PerformanceAnalysisKit';
import { AppGlobal } from '../AppGlobal';
import { fail, ModuleSupport } from './ModuleSupport';

interface NotifyArgs {
  id?: string;
  title?: string;
  body?: string;
  channel?: string;
  link?: string;
  count?: number;
  progress?: number;
}

interface TokenResult {
  ok: boolean;
  provider: string;
  token: string;
}

/**
 * 通知与推送 Module（异步）。协议见 docs/modules/bridge.md（共享层实现 shared-core/.../bridge/ChannelServices.kt）。
 * 远程推送走 Push Kit：需要在 AppGallery Connect 开通推送并在 module.json5 配置 client_id，否则 register 返回 failed。
 * 点击通知由 EntryAbility 从 want.uri 取链接（本地通知与 Push Kit 的 clickAction.uri 相同）。
 */
export class KRPushModule extends KuiklyRenderBaseModule {
  static readonly MODULE_NAME = 'KRPushModule';
  /** 同一条通知靠 label 区分，数字 id 固定 */
  private static readonly ID = 1;
  private static readonly PROGRESS_TEMPLATE = 'downloadTemplate';
  private static readonly PROGRESS_TIMEOUT_MS = 30 * 60 * 1000;

  syncMode(): boolean {
    return false;
  }

  call(method: string, params: KRAny, callback: KuiklyRenderCallback | null): KRAny {
    const a = ModuleSupport.parse<NotifyArgs>(params);
    switch (method) {
      case 'register':
        this.register(callback);
        break;
      case 'show':
        this.show(a).catch((e: BusinessError) => {
          hilog.warn(0x30, 'CarAI', 'notify failed %{public}d', e.code ?? -1);
        });
        break;
      case 'cancel':
        notificationManager.cancel(KRPushModule.ID, a.id ?? '').catch(() => {});
        break;
      case 'cancelAll':
        notificationManager.cancelAll().catch(() => {});
        break;
      case 'setBadge':
        notificationManager.setBadgeNumber(a.count ?? 0).catch(() => {});
        break;
      default:
        break;
    }
    return null;
  }

  private register(callback: KuiklyRenderCallback | null): void {
    pushService.getToken().then((token: string) => {
      const r: TokenResult = { ok: true, provider: 'hms', token: token };
      ModuleSupport.reply(callback, r);
    }).catch((e: BusinessError) => {
      ModuleSupport.reply(callback, fail('failed', `${e.code} ${e.message}`));
    });
  }

  private static slot(channel: string): notificationManager.SlotType {
    switch (channel) {
      case 'vehicle':
        return notificationManager.SlotType.SOCIAL_COMMUNICATION;
      case 'marketing':
        return notificationManager.SlotType.CONTENT_INFORMATION;
      default:
        return notificationManager.SlotType.SERVICE_INFORMATION;
    }
  }

  private async show(a: NotifyArgs): Promise<void> {
    const ctx = AppGlobal.context;
    if (!ctx) {
      return;
    }
    const want: Want = { bundleName: ctx.abilityInfo.bundleName, abilityName: ctx.abilityInfo.name };
    if (a.link) {
      want.uri = a.link;
      want.parameters = { 'source': 'push' };
    }
    const info: wantAgent.WantAgentInfo = {
      wants: [want],
      actionType: wantAgent.OperationType.START_ABILITY,
      // 不同通知要用不同的 requestCode，否则会共用同一个链接
      requestCode: KRPushModule.hash(a.id ?? ''),
      actionFlags: [wantAgent.WantAgentFlags.UPDATE_PRESENT_FLAG],
    };
    const agent: WantAgent = await wantAgent.getWantAgent(info);
    const request: notificationManager.NotificationRequest = {
      id: KRPushModule.ID,
      label: a.id ?? '',
      notificationSlotType: KRPushModule.slot(a.channel ?? 'service'),
      tapDismissed: true,
      wantAgent: agent,
      content: {
        notificationContentType: notificationManager.ContentType.NOTIFICATION_CONTENT_BASIC_TEXT,
        normal: { title: a.title ?? '', text: a.body ?? '' },
      },
    };
    if (a.progress !== undefined) {
      // 静默更新；App 被结束后没人再更新，过期自动消失
      request.notificationSlotType = notificationManager.SlotType.CONTENT_INFORMATION;
      request.isAlertOnce = true;
      request.tapDismissed = false;
      request.autoDeletedTime = Date.now() + KRPushModule.PROGRESS_TIMEOUT_MS;
      if (await notificationManager.isSupportTemplate(KRPushModule.PROGRESS_TEMPLATE)) {
        // 字段名是系统模板规定的
        const data: Record<string, Object> = { 'title': a.title ?? '', 'fileName': a.body ?? '', 'progressValue': a.progress };
        request.template = { name: KRPushModule.PROGRESS_TEMPLATE, data: data };
      }
    }
    await notificationManager.publish(request);
  }

  private static hash(s: string): number {
    let h = 0;
    for (let i = 0; i < s.length; i++) {
      h = (h * 31 + s.charCodeAt(i)) % 1000000007;
    }
    return h;
  }
}
