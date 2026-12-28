import router from '@ohos.router';
import { AppHost, ApiResult } from '../kuikly/host/AppHost';
import { PageStack, RouteParams } from '../kuikly/PageStack';

interface SessionView {
  nickname?: string;
  phone?: string;
}

interface EnvView {
  name?: string;
  apiBaseUrl?: string;
}

interface ThemeView {
  mode?: string;
  dark?: boolean;
}

/**
 * 原生页面 + 共享逻辑示例（「逻辑跨端、页面原生」，见 docs/guide/native-page.md）。
 * Kuikly 里 Router.push(Pages.NATIVE_PROFILE) / Router.push("native/demo") 打开（页面名 native/xxx）。
 * 页面是 ArkUI，登录态 / 环境 / 主题 / 埋点 / 路由全部走共享层 AppHost，与 Kuikly 页面是同一份数据。
 */
@Entry
@Component
struct NativeDemo {
  @State name: string = '';
  @State params: string = '';
  @State status: string = '';
  @State output: string = '';
  private session: SessionView | null = null;
  private env: EnvView | null = null;
  private theme: ThemeView | null = null;
  private subscriptions: number[] = [];
  private enterTime: number = 0;

  aboutToAppear(): void {
    const p = router.getParams() as RouteParams | undefined;
    this.name = (p?.page ?? '').replace('native/', '');
    this.params = JSON.stringify(p?.data ?? null);
    // 订阅共享状态：Kuikly 页面里登录 / 退出 / 切主题，这里同步刷新
    this.subscriptions.push(AppHost.subscribe('session', (r: ApiResult) => {
      this.session = r.data ? r.data as SessionView : null;
      this.refresh();
    }));
    this.subscriptions.push(AppHost.subscribe('env', (r: ApiResult) => {
      this.env = r.data ? r.data as EnvView : null;
      this.refresh();
    }));
    this.subscriptions.push(AppHost.subscribe('theme', (r: ApiResult) => {
      this.theme = r.data ? r.data as ThemeView : null;
      this.refresh();
    }));
  }

  aboutToDisappear(): void {
    this.subscriptions.forEach((id) => AppHost.cancel(id));
    this.subscriptions = [];
  }

  onPageShow(): void {
    this.enterTime = Date.now();
    AppHost.call('tracker.pageView', { 'page': this.pageName() } as Record<string, Object>);
  }

  onPageHide(): void {
    AppHost.call('tracker.pageLeave', { 'page': this.pageName(), 'durationMs': Date.now() - this.enterTime } as Record<string, Object>);
  }

  private pageName(): string {
    return `native/${this.name}`;
  }

  private refresh(): void {
    const user = this.session ? `${this.session.nickname}（${this.session.phone}）` : '未登录';
    const envText = this.env ? `${this.env.name}  ${this.env.apiBaseUrl}` : '-';
    const themeText = this.theme?.dark ? '深色' : '浅色';
    this.status = `登录态：${user}\n环境：${envText}\n主题：${themeText}`;
  }

  private show(r: ApiResult): void {
    this.output = r.ok ? JSON.stringify(r.data ?? null) : `失败：${r.message}（${r.code}）`;
  }

  /** 转场由 PageStack 按当前栈顶页面决定（右滑 / 底部弹出 / 淡入 / 无），系统每次播放前重新读取 */
  pageTransition() {
    PageTransitionEnter({ type: RouteType.Push, duration: PageStack.motion.duration, curve: Curve.FastOutSlowIn })
      .translate({ x: PageStack.motion.x, y: PageStack.motion.y })
      .opacity(PageStack.motion.opacity)
    PageTransitionExit({ type: RouteType.Push, duration: PageStack.motion.duration, curve: Curve.FastOutSlowIn })
      .translate({ x: PageStack.motion.underX })
    PageTransitionEnter({ type: RouteType.Pop, duration: PageStack.motion.duration, curve: Curve.FastOutSlowIn })
      .translate({ x: PageStack.motion.underX })
    PageTransitionExit({ type: RouteType.Pop, duration: PageStack.motion.duration, curve: Curve.FastOutSlowIn })
      .translate({ x: PageStack.motion.x, y: PageStack.motion.y })
      .opacity(PageStack.motion.opacity)
  }

  build() {
    Scroll() {
      Column({ space: 12 }) {
        Text('鸿蒙 ArkUI 原生页面 · 共享逻辑')
          .fontSize(20)
          .fontWeight(FontWeight.Bold)
        Text(`${this.pageName()}\n参数：${this.params}`)
          .fontSize(13)
          .fontColor('#888888')
        Text(this.status)
          .fontSize(15)
          .width('100%')
          .padding(12)
          .backgroundColor('#F2F3F5')
          .borderRadius(8)
        Button('登录（mock：13812345678 / 123456）').width('100%').onClick(() => {
          AppHost.call('auth.login', { 'phone': '13812345678', 'code': '123456' } as Record<string, Object>).then((r) => this.show(r));
        })
        Button('退出登录').width('100%').onClick(() => {
          AppHost.call('auth.logout').then((r) => this.show(r));
        })
        Button('切换深色 / 浅色').width('100%').onClick(() => {
          AppHost.call('theme.set', { 'mode': this.theme?.dark ? 'light' : 'dark' } as Record<string, Object>);
        })
        Button('上报点击埋点').width('100%').onClick(() => {
          const extra = { 'page': this.pageName() } as Record<string, Object>;
          AppHost.call('tracker.click', { 'id': 'native_demo_btn', 'params': extra } as Record<string, Object>)
            .then((r) => this.show(r));
        })
        // 经共享层路由：有前置条件（登录 / 协议 / 绑车）的页面会先跳引导页（与 Kuikly 页面同一套规则）
        Button('打开「我的」（需登录）').width('100%').onClick(() => {
          AppHost.call('router.push', { 'page': 'profile' } as Record<string, Object>);
        })
        Button('app.info').width('100%').onClick(() => {
          AppHost.call('app.info').then((r) => this.show(r));
        })
        Text(this.output)
          .fontSize(13)
          .width('100%')
        Button('返回并带结果').width('100%').onClick(() => {
          AppHost.call('router.back', { 'result': '来自原生页面' } as Record<string, Object>);
        })
        Button('回主页「服务」').width('100%').onClick(() => {
          AppHost.call('router.toMain', { 'tab': 'service' } as Record<string, Object>);
        })
      }
      .padding(20)
      .width('100%')
    }
    .width('100%')
    .height('100%')
  }
}
