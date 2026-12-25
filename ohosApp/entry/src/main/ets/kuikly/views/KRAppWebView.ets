import { KRAny, KRRecord, KuiklyRenderBaseView, KuiklyRenderCallback } from '@kuikly-open/render';
import { ComponentContent } from '@kit.ArkUI';
import { webview } from '@kit.ArkWeb';

const EVENTS: string[] = ['onProgress', 'onState', 'onError', 'onMessage', 'onOpenUrl'];

/** 注入到网页的 window.CarAI */
class WebBridge {
  private handler: (data: string) => void;

  constructor(handler: (data: string) => void) {
    this.handler = handler;
  }

  postMessage(data: string): void {
    this.handler(String(data));
  }
}

/** 内嵌网页（共享层 AppWebView 的鸿蒙落地）。协议见 docs/modules/native-view.md，改动需三端同步 */
export class KRAppWebView extends KuiklyRenderBaseView {
  static readonly VIEW_NAME = 'KRAppWebView';
  readonly controller: webview.WebviewController = new webview.WebviewController();
  readonly bridge: WebBridge = new WebBridge((data: string) => {
    this.emit('onMessage', { 'data': data, 'url': this.currentUrl });
  });
  private events: Map<string, KuiklyRenderCallback> = new Map();
  private hosts: string[] = [];
  private allowHttp: boolean = false;
  private url: string = '';
  private html: string = '';
  private attached: boolean = false;
  private loading: boolean = false;
  private currentUrl: string = '';
  private title: string = '';

  createArkUIView(): ComponentContent<KuiklyRenderBaseView> {
    return new ComponentContent<KuiklyRenderBaseView>(this.getUIContext() as UIContext,
      wrapBuilder<[KuiklyRenderBaseView]>(buildWebView), this);
  }

  setProp(propKey: string, propValue: KRAny | KuiklyRenderCallback): boolean {
    if (EVENTS.includes(propKey)) {
      this.events.set(propKey, propValue as KuiklyRenderCallback);
      return true;
    }
    switch (propKey) {
      case 'allowedHosts':
        this.hosts = (propValue as string).split(',').map((h: string) => h.trim().toLowerCase().replace(/^\.+|\.+$/g, '')).filter((h: string) => h.length > 0);
        return true;
      case 'allowHttp':
        this.allowHttp = Number(propValue) === 1;
        return true;
      case 'url':
        this.url = propValue as string;
        this.html = '';
        this.load();
        return true;
      case 'html':
        this.html = propValue as string;
        this.load();
        return true;
      default:
        return super.setProp(propKey, propValue);
    }
  }

  call(method: string, params: KRAny, callback: KuiklyRenderCallback | null): void {
    if (!this.attached) {
      super.call(method, params, callback);
      return;
    }
    switch (method) {
      case 'reload':
        this.controller.refresh();
        break;
      case 'stop':
        this.controller.stop();
        break;
      case 'goBack':
        this.controller.backward();
        break;
      case 'goForward':
        this.controller.forward();
        break;
      case 'evaluate':
        this.controller.runJavaScript(params as string, (error, result) => {
          callback?.({ 'result': error ? '' : this.decode(result) });
        });
        break;
      default:
        super.call(method, params, callback);
    }
  }

  onDestroy(): void {
    this.events.clear();
    super.onDestroy();
  }

  /** 组件挂载后控制器才可用 */
  onAttached(): void {
    this.attached = true;
    this.load();
  }

  private load(): void {
    if (!this.attached) {
      return;
    }
    if (this.html.length > 0) {
      this.controller.loadData(this.html, 'text/html', 'UTF-8');
    } else if (this.url.length > 0) {
      this.controller.loadUrl(this.url);
    }
  }

  /** 系统返回 JSON 编码后的值；字符串去掉引号，与另外两端一致 */
  private decode(result: string): string {
    if (!result || result === 'null' || result === 'undefined') {
      return '';
    }
    if (result.startsWith('"')) {
      try {
        return JSON.parse(result) as string;
      } catch (e) {
        return result;
      }
    }
    return result;
  }

  canLoad(url: string): boolean {
    const lower = url.toLowerCase();
    // loadData 加载的内容以 data: / about: 地址出现
    if (lower.startsWith('about:') || (this.html.length > 0 && lower.startsWith('data:text/html'))) {
      return true;
    }
    if (!lower.startsWith('https://') && !(this.allowHttp && lower.startsWith('http://'))) {
      return false;
    }
    if (this.hosts.length === 0) {
      return true;
    }
    const authority = lower.substring(lower.indexOf('://') + 3).split(/[\/\\?#]/)[0];
    const host = authority.substring(authority.lastIndexOf('@') + 1).split(':')[0];
    return this.hosts.some((h: string) => host === h || host.endsWith('.' + h));
  }

  emit(name: string, data: KRRecord): void {
    this.events.get(name)?.(data);
  }

  update(loading: boolean, url: string, title?: string): void {
    this.loading = loading;
    this.currentUrl = url;
    if (title !== undefined) {
      this.title = title;
    }
    this.emit('onState', {
      'url': url,
      'title': this.title,
      'canGoBack': this.controller.accessBackward(),
      'canGoForward': this.controller.accessForward(),
      'loading': this.loading
    });
  }

  onTitle(title: string): void {
    this.update(this.loading, this.currentUrl, title);
  }

  onHistory(url: string): void {
    this.update(this.loading, url);
  }

  fail(code: number, message: string, url: string): void {
    this.loading = false;
    this.emit('onError', { 'code': code, 'message': message, 'url': url });
  }
}

@Component
struct AppWebComponent {
  renderView: KRAppWebView | null = null;

  build() {
    Web({ src: '', controller: this.renderView!.controller })
      .width('100%')
      .height('100%')
      .backgroundColor(Color.Transparent)
      .javaScriptAccess(true)
      .domStorageAccess(true)
      .fileAccess(false)
      .geolocationAccess(false)
      .mixedMode(MixedMode.None)
      .textZoomRatio(100)
      .javaScriptProxy({
        object: this.renderView!.bridge,
        name: 'CarAI',
        methodList: ['postMessage'],
        controller: this.renderView!.controller
      })
      .onControllerAttached(() => this.renderView?.onAttached())
      .onLoadIntercept((event) => {
        const url = event.data.getRequestUrl();
        if (this.renderView?.canLoad(url)) {
          return false;
        }
        // iframe 里的非网页链接不触发跳转，防止广告自动拉起 App
        if (event.data.isMainFrame()) {
          this.renderView?.emit('onOpenUrl', { 'url': url });
        }
        return true;
      })
      // 不支持下载，交给共享层决定（通常转系统浏览器）
      .onDownloadStart((event) => this.renderView?.emit('onOpenUrl', { 'url': event.url }))
      .onProgressChange((event) => this.renderView?.emit('onProgress', { 'progress': event.newProgress / 100 }))
      .onTitleReceive((event) => this.renderView?.onTitle(event.title))
      .onPageBegin((event) => this.renderView?.update(true, event.url))
      .onPageEnd((event) => this.renderView?.update(false, event.url))
      .onRefreshAccessedHistory((event) => this.renderView?.onHistory(event.url))
      .onErrorReceive((event) => {
        if (event.request.isMainFrame()) {
          this.renderView?.fail(event.error.getErrorCode(), event.error.getErrorInfo(), event.request.getRequestUrl());
        }
      })
      .onSslErrorEventReceive((event) => {
        event.handler.handleCancel();
        this.renderView?.fail(-3, '证书不可信', '');
      })
      .onRenderExited(() => this.renderView?.fail(-2, '网页已崩溃', ''))
  }
}

@Builder
function buildWebView(view: KuiklyRenderBaseView) {
  AppWebComponent({ renderView: view as KRAppWebView })
}
