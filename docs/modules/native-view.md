# 原生视图（视频、内嵌网页、Lottie 动画）

**职责**：把系统自带的界面能力（播放器、浏览器内核）嵌进 Kuikly 页面。没有界面的能力走 Module，见 [bridge.md](bridge.md)。

页面里只用 uikit 的组件，不直接碰原生视图：

| 组件 | 共享侧 | Android | iOS | 鸿蒙 |
|---|---|---|---|---|
| `AppVideo` | Kuikly 内置 `VideoView`（`KRVideoView`），由宿主提供播放器 | `view/SystemVideoView.kt`（MediaPlayer + TextureView），`MainApplication` 注册 | `Views/KRVideoHandler.m`（AVPlayer），`+load` 自动注册 | `views/AppKRVideoAdapter.ets`（ArkUI Video），`EntryAbility` 注册 |
| `AppWebView` | `components/media/WebNativeView.kt`（`KRAppWebView`） | `view/KRAppWebView.kt`（WebView），`KuiklyRenderActivity.registerExternalRenderView` 注册 | `Views/KRAppWebView.m`（WKWebView），类名即视图名，自动发现 | `views/KRAppWebView.ets`（ArkWeb），`KuiklyViewDelegate` 注册 |
| `AppLottie` | `components/media/LottieNativeView.kt`（`KRLottieView`） | `view/KRLottieView.kt`（lottie-android） | `Views/KRLottieView.m` + `Modules/Swift/KRLottiePlayer.swift`（lottie-ios） | `views/KRLottieView.ets`（@ohos/lottie，Canvas） |
| `Scene3D` | 见 [scene3d.md](scene3d.md) | `view/scene3d/`（Filament） | `Scene3D/`（Filament） | `views/scene3d/`（ArkGraphics 3D） |

> 验证情况：Android、iOS 已编译；鸿蒙代码对照 Kuikly 2.32.0 渲染层编写，**尚未编译**。三端都没有上真机。

## 视频 AppVideo

```kotlin
val video = rememberVideoState()
AppVideo(url, Modifier.fillMaxWidth().aspectRatio(16f / 9f), video, cover = coverUrl, onFullscreen = {
    video.pause()
    Router.push(Pages.VIDEO, mapOf("url" to url, "start" to video.positionMs))
})
video.play(); video.pause(); video.seekTo(5000); video.retry()
video.status; video.positionMs; video.durationMs; video.muted
```

- 点播放前只显示封面，不创建播放器；滑出屏幕、页面切后台自动暂停，回来继续。
- 组件不自己弹全屏：`onFullscreen` 交给页面，现成的全屏页是 `Pages.VIDEO`（竖屏；横屏需要宿主放开方向锁定，未做）。

**扩展协议**：Kuikly 的 `VideoView` 没有跳转方法，用自定义属性 `seekTo`，值为 `毫秒#序号#跳转后是否播放(0/1)`。序号保证连续跳到同一位置也会触发。三端播放器都要处理它。状态与时间（毫秒）用 Kuikly 自带的回调。

**Android 播放器取舍**：系统 MediaPlayer 不增加包体，够用于 mp4 和普通 HLS；需要自适应码率、边播边缓存、DRM 或更一致的机型表现时换 media3 ExoPlayer（包体会增加），只改 `SystemVideoView.kt`。

## 内嵌网页 AppWebView

```kotlin
val web = rememberWebViewState()
AppWebView(url, Modifier.fillMaxSize(), web,
    rules = WebUrlRules(allowedHosts = listOf("example.com")),   // 可选：只允许自家域名（含子域名）
    onMessage = { json -> … },                                    // 网页 → App
    onExternal = { url -> … })                                    // 拨号、地图、白名单外的网站
web.postMessage("""{"type":"theme","dark":true}""")               // App → 网页
web.evaluate("document.title") { title -> … }
```

网页一侧（三端相同）：

```js
window.CarAI.postMessage(JSON.stringify({ type: 'close' }))      // 参数必须是字符串
window.addEventListener('carai', e => console.log(e.detail))     // 收 App 的消息，detail 已解析
```

`AppWebView` 只负责显示和收发消息。要给网页开放登录、分享、扫码等能力，用上一层的 `WebContainer` / `Router.openWeb`，见 [web.md](web.md)。

### 安全规则（`core.util.WebUrlRules`）

| 链接 | 处理 |
|---|---|
| https 且域名允许 | 当前网页打开 |
| http | 拦截；`allowHttp = true` 才放行 |
| `carai://` | 交给 Router，照常经过前置条件校验 |
| 白名单外的 https、`tel:`、`mailto:`、地图等 | `onExternal`，由页面决定（`WebContainer` 会先弹确认） |
| `file` `javascript` `data` `intent` `content` `blob` 等 | 拦截 |

此外：禁用文件访问、定位和混合内容，证书错误一律不放行；iframe 里的非网页链接不会触发跳转。消息只接收规则允许的页面。

已知限制：
- Android 与鸿蒙的 `CarAI` 对 iframe 也可见，来源按主页面地址判断。直接用 `onMessage` 时敏感操作不要只凭网页消息执行；`WebContainer` 用凭证区分了来源。
- 不在 App 里保存下载的文件：转 `onExternal`，`WebContainer` 会先问再交给系统浏览器。需要登录才能下载的文件，浏览器里没有登录态；`blob:` 生成的文件不支持。
- `<input type=file>` 三端都能选文件；Android 上 `capture`（直接拍照）不生效，只能从已有文件里选。
- 键盘弹起时网页会让出被挡住的部分：iOS 由系统处理，Android 由 `KRAppWebView` 按系统键盘区域处理（Android 11 起，更低版本不会上移），鸿蒙用 ArkWeb 默认行为。三端都还没有在真机确认。
- 打开的是 http 或白名单外的地址时，`state.error.code == WEB_NOT_ALLOWED`。

### KRAppWebView 协议

| 类型 | 名称 | 说明 |
|---|---|---|
| 属性 | `allowedHosts` | 逗号分隔的域名，空 = 不限；要先于 url 设置 |
| | `allowHttp` | 1 / 0 |
| | `url` / `html` | 二选一；原生端等同一批属性设置完再加载 |
| 事件 | `onProgress` | `{progress: 0–1}` |
| | `onState` | `{url, title, canGoBack, canGoForward, loading}` |
| | `onError` | `{code, message, url}`，仅主文档；-2 = 网页进程崩溃 |
| | `onMessage` | `{data, url}`，url 为来源页面 |
| | `onOpenUrl` | `{url}`，不能就地打开的链接和文件下载，共享侧再分类（`WebUrlRules.classifyHandedBack`） |
| 方法 | `reload` `stop` `goBack` `goForward` | 无参数 |
| | `evaluate` | 参数为脚本，回调 `{result}`：字符串原样，其他类型 JSON 文本，无值为空串 |

## Lottie 动画 AppLottie

```kotlin
AppLottie("lottie/charging.json", Modifier.size(120.dp))                                        // 循环
AppLottie("lottie/success.json", Modifier.size(96.dp), loop = false, onFinish = { Router.back() })
AppLottie("lottie/success.json", Modifier.size(96.dp), progress = pulled)                       // 跟随下拉、滑块
```

- 文件放仓库根目录的 `assets/lottie/`，三端共用：Android 直接打进安装包，iOS 由 Xcode 工程引用整个目录，鸿蒙由 `ohosApp/build_shared.sh` 拷到 rawfile（加了文件要重跑）。也可以传下载到本地的绝对路径。
- App 在后台、所在 Tab 没选中时自动暂停；减弱动效时停在 `stillProgress` 那一帧，不循环的照常回调 `onFinish`。
- 打不开时显示 `fallback` 并写日志，不会崩溃。
- 目录里的三个示例由 `python3 tools/lottie/samples.py` 生成，可以删。

**给设计师的要求**：After Effects 用 Bodymovin 导出 .json；只用形状图层、路径、裁剪路径、位移 / 缩放 / 旋转 / 透明度这些基础功能，三端效果才一致；文字转成形状；图片内嵌在 json 里；不用表达式、图层效果和 3D 图层。颜色写死在文件里，不跟随深色模式，浅色深色都要看得清。每个文件都要三端真机看一遍。

### KRLottieView 协议

| 类型 | 名称 | 说明 |
|---|---|---|
| 属性 | `source` | 安装包里的相对路径，或本地绝对路径；原生端等同一批属性设置完再加载 |
| | `loop` | 1 循环 / 0 只播一次 |
| | `speed` | 播放速度，大于 0 |
| | `progress` | 0–1 停在这一帧；负数表示不指定 |
| | `playing` | 1 播放：暂停过就接着播，播完的从头播 / 0 暂停 |
| 事件 | `onFinish` | 不循环时播完，无内容 |
| | `onError` | `{message}`，文件不存在或内容有误 |

## 毛玻璃 GlassBackground

共享层用 Kuikly 的 `BlurView`。iOS / 鸿蒙由系统合成；Android 自带实现每帧在主线程用软件画布重画背后的页面，会让滑动掉帧，所以宿主用同名的 `GlassBlurView` 替换（`KuiklyRenderActivity.registerExternalRenderView`），由 GPU 模糊。
Android 11 及以下没有 GPU 模糊，自动改用接近不透明的底色；Android 上没传 `backdrop` 时也一样。

## 新增一个原生视图

1. **共享侧**（`uikit/components/media/`）：`class XxxView : DeclarativeBaseView<XxxAttr, XxxEvent>()`，`viewName()` 返回 `KRXxxView`。属性写 `"key" with value`，事件写 `register("onX") { it as? JSONObject }`，方法写 `performTaskWhenRenderViewDidLoad { renderView?.callMethod(...) }`。
2. **包成组件**：`MakeKuiklyComposeNode({ XxxView() }, modifier, viewInit = { 事件 }, viewUpdate = { 属性 })`。必须有明确宽高，事件放 `viewInit`（只执行一次）。
3. **Android**：继承 `FrameLayout` 并实现 `IKuiklyRenderViewExport`（`setProp` / `call` / `onDestroy`），未识别的键交给 `super`；在 `KuiklyRenderActivity.registerExternalRenderView` 加一行。
4. **iOS**：类名 = 视图名，实现 `KuiklyRenderViewExportProtocol`；属性写 `setCss_<key>:`，方法写 `css_<method>:`。新增 `.m` / `.mm` / `.cpp` 后运行 `scripts/gen_xcodeproj.rb`；`.mm` 里用不了 `KUIKLY_CALL_CSS_METHOD`，自己写 `hrv_callWithMethod`。
5. **鸿蒙**：继承 `KuiklyRenderBaseView`，内容宽高写 100%；在 `KuiklyViewDelegate.getCustomRenderViewCreatorRegisterMap` 加一行。
6. 在本文档登记协议，在 `toolbox/catalog/MediaDemos.kt` 加演示。

注意：
- Kotlin 侧相同的属性值不会重复下发，「动作」类属性要带序号。
- `Modifier` 透明度为 0 时 Kuikly 不绘制该节点，图片也不会开始加载。
- `LayoutCoordinates.boundsInWindow()` 在 Kuikly 2.32.0 会直接抛异常，用 `boundsInRoot()`。

## 测试

- 地址规则：`shared-core` 的 `MediaUtilTest`。
- Lottie：androidApp 的 `KRLottieViewTest`；`scripts/preview.sh 'component_demo?id=lottie'` 能看到真实画面（Android 渲染）。
- 预览：`scripts/preview.sh 'component_demo?id=video' 'component_demo?id=web_view'`。预览里视频是模拟播放器，网页内容不渲染，播放器和浏览器内核必须上真机验证。

## 自定义视图属性
共享层用 `Modifier.setProp(名称, 值)` 设置、Kuikly 不认识的属性，由三端自己处理。视图会被复用，要能还原。

| 属性 | 值 | Android `view/ViewProps.kt` | iOS `Views/KRViewProps.m` | 鸿蒙 `cpp/view_props.cpp` |
|---|---|---|---|---|
| `a11yHidden` | `"1"` 读屏跳过它和里面所有内容，`"0"` 恢复 | `importantForAccessibility` | `accessibilityElementsHidden` | `NODE_ACCESSIBILITY_MODE` |
| `decodeToView` | `"1"`，只有鸿蒙用，见 [components](components.md) | — | — | `NODE_IMAGE_AUTO_RESIZE` |
