import { KRAny, KuiklyRenderBaseModule, KuiklyRenderCallback } from '@kuikly-open/render';
import { systemShare } from '@kit.ShareKit';
import { uniformTypeDescriptor } from '@kit.ArkData';
import { fileUri } from '@kit.CoreFileKit';
import { common } from '@kit.AbilityKit';
import { AppGlobal } from '../AppGlobal';
import { fail, ModuleSupport } from './ModuleSupport';

export interface ShareArgs {
  channel?: string;
  type?: string;
  url?: string;
  title?: string;
  description?: string;
  image?: string;
}

/**
 * 微信、微博、抖音、小红书等分享 SDK 的接入点，写好后加进 `KRShareModule.adapters`（docs/modules/share.md）。
 * SDK 的初始化写在 KRSystemModule 的 initSdk，由启动任务决定时机。
 */
export interface ShareAdapter {
  /** 能分享的渠道 id（见共享层 ShareChannel），没装对应 App 时不要返回 */
  channels(): string[];
  /**
   * 参数同 bridge.md 的 share；image 是网络图片时要自己下载并压到 SDK 要求的大小。
   * 返回空字符串表示成功，否则是 cancelled / failed。SDK 不告诉结果时按成功算。
   */
  share(context: common.UIAbilityContext, channel: string, content: ShareArgs): Promise<string>;
}

interface ChannelsResult {
  ok: boolean;
  channels: string[];
}

interface OkResult {
  ok: boolean;
}

/** 分享 Module（异步单次）。协议见 docs/modules/bridge.md。系统分享面板内置，其他渠道由 ShareAdapter 提供 */
export class KRShareModule extends KuiklyRenderBaseModule {
  static readonly MODULE_NAME = 'KRShareModule';
  static readonly adapters: ShareAdapter[] = [];

  syncMode(): boolean {
    return false;
  }

  call(method: string, params: KRAny, callback: KuiklyRenderCallback | null): KRAny {
    if (method === 'channels') {
      const r: ChannelsResult = { ok: true, channels: ['system'] };
      KRShareModule.adapters.forEach((a: ShareAdapter) => r.channels.push(...a.channels()));
      ModuleSupport.reply(callback, r);
    }
    if (method === 'share') {
      this.share(ModuleSupport.parse<ShareArgs>(params))
        .then((r: Object) => ModuleSupport.reply(callback, r))
        .catch((e: Error) => ModuleSupport.reply(callback, fail('failed', e.message ?? '分享失败')));
    }
    return null;
  }

  private async share(a: ShareArgs): Promise<Object> {
    const ctx = AppGlobal.context;
    const channel = a.channel ?? '';
    if (!ctx) {
      return fail('failed', '页面未就绪');
    }
    if (channel === 'system') {
      await KRShareModule.shareToSystem(ctx, a);
    } else {
      const adapter = KRShareModule.adapters.find((it: ShareAdapter) => it.channels().includes(channel));
      if (!adapter) {
        return fail('unsupported', `没有接入 ${channel}`);
      }
      const code = await adapter.share(ctx, channel, a);
      if (code.length > 0) {
        return fail(code, '分享失败');
      }
    }
    const r: OkResult = { ok: true };
    return r;
  }

  private static async shareToSystem(ctx: common.UIAbilityContext, a: ShareArgs): Promise<void> {
    const path = a.image ?? '';
    const image: systemShare.SharedRecord = {
      utd: path.endsWith('.png') ? uniformTypeDescriptor.UniformDataType.PNG : uniformTypeDescriptor.UniformDataType.JPEG,
      uri: fileUri.getUriFromPath(path),
    };
    const link: systemShare.SharedRecord = {
      utd: uniformTypeDescriptor.UniformDataType.HYPERLINK,
      content: a.url ?? '',
      title: a.title ?? '',
      description: a.description ?? '',
    };
    const data = new systemShare.SharedData(a.type === 'image' ? image : link);
    await new systemShare.ShareController(data).show(ctx, {
      previewMode: systemShare.SharePreviewMode.DEFAULT,
      selectionMode: systemShare.SelectionMode.SINGLE,
    });
  }
}
