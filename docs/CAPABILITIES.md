# 能力速查：动手写之前先在这里找

页面里用 `core`（等于 `graph.core`、`Kit.core`，类型 `CoreGraph`）和 `graph`（`AppGraph`）。找到入口后再打开右边的文档看用法。**这里有的，不要自己另写一份。** 加了新能力，在同一次提交里加一行。

| 能力 | 入口 | 文档 |
|---|---|---|
| 网络 | `graph.apiClient`（`HttpClient`）：`get/post/put/delete<T>`、`requestJson/requestText/requestRaw`、`upload`、`download`（`resume = true` 断点续传）、`sse`（流式），返回 `AppResult<T>`；接口缓存：请求带 `headers = HttpCache.STORE` 才存，用 `cached<T>` 主动读；某个域名的 AK / 签名 / 自签名证书登记在 `domain/env/ApiHosts.kt`；拦截器链；`ApiEnvelope.unwrap()`；有备用方案的能力用熔断 `core.breakers["名称"].run { }`；三端 OkHttp / Alamofire / NetworkKit http | [network](modules/network.md) |
| 登录态 | `graph.sessionManager.state`；写操作成功后要通知别处的包在 `sameLogin { }` 里；登录前置条件见「路由」 | [session](modules/session.md) |
| 存储 | 属于账号的数据放 `core.accounts.current`（注销时整个清空，键里不写用户 id），换账号也还在的放 `core.kv(KvIds.X)`（MMKV，`by kv.boolean("k")` 委托、`getObject/putObject`）；`core.files`（`Paths`）；临时文件放 `CacheDirs` 登记的目录；占用统计与清理 `core.storage` | [storage](modules/storage.md) |
| 日志 | `Logger("Tag")`，自动脱敏；INFO 以上写文件 `core.fileLog`，意见反馈时经用户同意附带上传 | [log](modules/log.md) |
| 脱敏 | `Masker.phone/idCard/vin/plate/...`；哪些字段怎么脱敏在 `MaskField.DEFAULTS` 加一行 | [mask](modules/mask.md) |
| 环境 | `graph.env`：`current: StateFlow`、`switchTo(id)`（现网 / 镜像 / 预发布，仅 debug 包可切，切换后登出） | [env](modules/env.md) |
| 真接口和 Mock 按业务切换 | 配置 `app.realApis=auth,service`，或调试面板「接口来源」；页面里 `graph.usesMock("vehicle")` | [network](modules/network.md) |
| 埋点 | `core.tracker.track/click/exposure`，原生 `TrackerAdapter` 接 SDK；页面 PV 由 BasePage 自动上报；列表曝光用 `rememberExposure` + `Modifier.exposure(..)` | [tracker](modules/tracker.md) |
| 权限 | `core.permissions.require(Permission.CAMERA)` | [permission](modules/permission.md) |
| 定位 | `core.location.current()`，`CoordinateConverter` WGS84/GCJ02/BD09 | [location](modules/location.md) |
| 加解密 | `core.crypto`：AES-GCM/CBC、RSA（原生）；`Digest` MD5/SHA/HMAC、`Codec`（纯 Kotlin） | [crypto](modules/crypto.md) |
| 路由 | `Router.push(Pages.X, params)` / `replace` / `back` / `backTo(delta 或页面名)` / `toMain(tab)` / `pushForResult`，链接用 `openUrl`（Deep Link，原生页面也走 `push`），网页用 `openWeb`；**外部链接只能打开 `RouteMeta(exported = true)` 的页面**，页面参数一律不可信；前置条件 `RouteMeta(requires = setOf(LoginRequired, AgreementRequired(..), VehicleRequired))`，按钮级 `Router.ensure(..)`，新条件加在 `domain/router/RouteRules.kt`；服务端链接用 `rememberLinkOpener()` | [router](modules/router.md) |
| 主题 | `core.theme`：`setMode(ThemeMode.DARK)` / `setSkin(id)`（主题包在 `AppSkins`）/ `setFontSize(..)`；UI 用 `AppColors` / `AppFonts` / `AppDimens` / `AppMotion`，行高写 `20.sp * AppFonts.scale` | [theme](modules/theme.md) |
| JSON | `AppJson`、`jsonBody(obj)`、`JsonExt`（`path("a.b[0]")`、`asString/asInt` 安全取值） | [json](modules/json.md) |
| 桌面快捷方式 / 进度通知 | `core.system.setShortcuts` / `pinShortcut`（内容在 `DesktopShortcuts`）；`LocalNotification(progress = 62, channel = NotifyChannel.PROGRESS)` | [util](modules/util.md)、[notify](modules/notify.md) |
| 设备信息 | `core.device`：机型、品牌、版本、构建号、渠道、`deviceId`（安装级）、`userAgent` | [util](modules/util.md) |
| 系统 | `core.system`：`dial` / `vibrate(HapticType)` / `openUrl` / `canOpenUrl` / `networkType()` / 剪贴板 / 状态栏 | [bridge](modules/bridge.md) |
| 图片 / 视频选择 | 上传页面一律用 `pickMedia(graph, overlay, MediaLimits(maxImages = 9, maxVideos = 1))` / `pickPhotos(..)`，数量、时长、大小都在 `MediaLimits` 里限制；底层是 `core.media.pickImages(PickOptions(maxCount = 9))` / `takePhoto()`，原生压缩后返回本地路径；`pickVideos(..)` 选或拍视频，不压缩、有大小上限；离开页面还要继续的上传用 `graph.uploads` | [media](modules/media.md) |
| 分享 | `overlay.share(ShareContent.Link(url, title, description, imageUrl))`：渠道面板 + 海报；存一块界面成图片用 `rememberSnapshotState`；接渠道 SDK 写 `ShareAdapter` | [share](modules/share.md) |
| 录音 / 播放音频 | `core.recorder.record()` 录到 `stop()` 才返回文件，音量看 `state`；`core.player.play(source)`；协程取消就是取消 | [audio](modules/audio.md) |
| 高风险操作确认 | 控车：先 `graph.vehicles.order(command)`，高风险的再 `overlay.approve(graph, order, ..)` 拿到 `approval`，最后 `control(order, approval)`；没有凭据会被拒绝。按钮直接用 `rememberVehicleControl(graph)`。场景 `graph.car.scenes`、安装车辆系统 `graph.car.software`、授权用车 `graph.car.shares` 同样是先 `order` 再带 `approval` 执行 | [verify](modules/verify.md) |
| 生物识别 | `core.biometric.authenticate("原因")`：只弹一次系统验证；控车不用它 | [biometric](modules/biometric.md) |
| 敏感操作验证 | `rememberVerify(graph)(SensitiveAction.X)` 拿到凭证，请求带 `ticket.headers`；指纹签名，用不了时自动改短信 | [verify](modules/verify.md) |
| 开屏 / 首页弹窗 | `graph.promotions`，后台下发、控制次数和时间；单独弹一张图用 `overlay.imagePopup(url)` | [promotion](modules/promotion.md) |
| 新功能引导 / 红点 | 引导 `AppGuide(id, ready, steps)`；红点 `graph.badges`，位置登记在 `domain/AppBadges.kt`，上级自动汇总 | [guide](modules/guide.md) |
| 桌面小组件 | `core.homeWidgets.update(id, HomeWidgetContent(..))`，三端原生显示；车况小组件由 `VehicleWidget` 更新 | [widget](modules/widget.md) |
| 安全存储 | `core.secure`：令牌、密钥（KV 不放敏感数据） | [secure](modules/secure.md) |
| 通知 / 推送 | `core.notifications.show(..)` / `requestPermission()`；推送 SDK 接 `KRPushModule` | [notify](modules/notify.md) |
| 扫码 | 页面用 `rememberScanner(graph)`；只取结果用 `core.scanner.scan()` | [scan](modules/scan.md) |
| 长连接 | `graph.socket`，消息类型加在 `RealtimeDispatcher`；断开期间不补发 | [socket](modules/socket.md) |
| 数据库 | `core.database(name, migrations)`，升级脚本只追加；几十条以内用 cache | [database](modules/database.md) |
| 远程配置 / 升级 | `graph.remoteConfig[Flags.X]`，开关登记在 `domain/config/Flags.kt`；`graph.updates` | [config](modules/config.md) |
| 灰度实验 | `rememberExperiment(graph, AppExperiments.X)`，登记在 `domain/config/AppExperiments.kt`，看到了才把它传给 `graph.experiments.exposed(..)`；不能用来关安全校验 | [config](modules/config.md) |
| 运营楼层 | 后台用 JSON 配一块界面：`OpsCard.parse` 检查后用 `RenderNode` 画，只能打开链接，有任何问题整块不显示；目前只在服务页 | [ops-card](guide/ops-card.md) |
| 启动任务 | `StartupTask(name, stage, reasons, after, needsPrivacy)` 登记，宿主调 `AppHost.launch(原因)`；耗时看调试面板 | [startup](modules/startup.md) |
| 性能 | `core.perf.trace("x")`；启动 / 页面 / 慢请求自动采集 | [perf](modules/perf.md) |
| 内存压力 | `core.memory.level`：让出能重新加载的东西；图片和装饰动画已处理 | [util](modules/util.md) |
| 全链路追踪 | 打开页面自动记录；自己记用 `core.tracer.start("x")` + `scope.launch(trace)`，不放令牌、VIN、正文 | [trace](modules/trace.md) |
| 草稿 / 搜索历史 / 位置恢复 | `core.drafts`、`graph.searchHistory(scene)`；App 被系统回收后回到原来的筛选用 `rememberRestored(key)`，列表位置传 `restoreKey` | [storage](modules/storage.md) |
| 屏幕控制 | `KeepScreenOn` / `SecureScreen` / `ScreenBrightness` / `LockOrientation` / `LightStatusBar`（顶部是深色图片时） / `rememberPageVisible`（离开页面自动还原） | [util](modules/util.md) |
| 分页 | `Paginator(scope, keyOf) { key, size -> repo.page(key, size) }` + UI `PagingList` / `PagingStaggeredGrid`（传 `cover` 会提前下载下一屏封面） | [paging](modules/paging.md) |
| 几个页面共用、不重复请求 | `KeptData` + `rememberKept`，下拉刷新用 `RefreshList` | [cache](modules/cache.md) |
| 看得见时静默更新，看不见就停 | `KeepFresh(间隔) { kept.freshen(间隔) }` | [cache](modules/cache.md) |
| 一块地方轮流显示几个页面，切回去不重新加载 | `KeepAlivePages(current, pages, { it.key }) { … }` | [util](modules/util.md) |
| 缓存 | `core.cache.load(key, serializer, maxAgeMs, CachePolicy.CACHE_THEN_NETWORK) { fetch }` | [cache](modules/cache.md) |
| 离线 | `core.offline`（`OfflineQueue`，断网时的写操作排队，联网后重放）；`core.network` 网络状态；列表用 `OfflineBanner` 提示 | [cache](modules/cache.md) |
| 崩溃 | `core.crash`：未捕获异常落盘、下次启动上报；面包屑自动记录；页面协程用 `rememberSafeScope()`（异常会上报并提示，不会闪退） | [crash](modules/crash.md) |
| 国际化 | 给用户看的字写在 `shared-core/i18n/` 的每个语言文件里（`"common_my_orders": "我的订单"`），代码只写 `i18n("common_my_orders")`，带参数 `i18n("ui_day_count", n)`；**不把文案写在代码里** ✓；日期 / 数字用 `AppFormats.current` | [i18n](modules/i18n.md) |
| 用别的业务模块 | `graph.carApi`（当前车、发送目的地）、`messageApi`（未读、屏蔽）、`communityApi`（举报）、`browsingApi`（浏览记录）；没有就在 `domain/contract` 加接口 | [module-interaction](guide/module-interaction.md) |
| 事件 | `core.events.post(PostPublished(id))` / `events<PostPublished>()`（跨页面通知；全局状态仍用 StateFlow） | [event](modules/event.md) |
| 地理 / 导航 | `Geo.distanceMeters/bearingDegrees`、`MapNavigation.apps(...)` + `system.openUrl` | [location](modules/location.md) |
| 格式化 / 轮询 | `Formats.count/price/distance/temperature/mileage`；`poll(intervalMs, timeoutMs) { PollStep }`（控车指令结果） | [util](modules/util.md) |
| 时间 | 注入 `AppClock`，不要直接 `Clock.System.now()`；`DateTimes.format/parse/relative` | [util](modules/util.md) |
| 工具 | `Debouncer/Throttler`、`Modifier.throttleClick`、`Validators`、`Ids.uuid()`、`Codec` | [util](modules/util.md) |
| Markdown | 显示用 `MarkdownText(text, streaming)`，解析用 `core.markdown.Markdown`（纯 Kotlin）；内容不可信：HTML 不解释，链接按外部链接处理，图片只加载 `imageHosts` 里的域名 | [markdown](modules/markdown.md) |
| 组件 | 109 个，**写 UI 前先到工具箱 / 文档里找有没有现成的**；失败提示用 `overlay.showError(error)`；弹层一律 `LocalOverlay` 或 `visible` 控制的组件，不自己画 | [components](modules/components.md)、[规范](guide/component-guidelines.md) |
| Lottie 动画 | `AppLottie("lottie/xxx.json", Modifier.size(..))`，文件放 `assets/lottie/`；简单动效先用 `uikit.motion` | [native-view](modules/native-view.md) |
| 3D 车模 | `Scene3D(..)` 只认识节点和材质，车模清单、涂装、撤销在 `domain/vehicle/livery`；必须处理 `scene.error`（换平面图）；换模型按 [车模规范](guide/car-model-spec.md)；爱车页用 `CarStage`，车上的标签用 `CarCallouts` | [scene3d](modules/scene3d.md) |
| 表单 | `class MyForm : AppFormState()` + `field(初始值, Rules.required(..), Rules.mobile())`，提交前 `validate()` | [components](modules/components.md) |
| 二维码 / 条形码 | 显示用 uikit 的 `QrCode`；编码是 `core.qrcode` | [components](modules/components.md) |
| 无障碍 | 图标按钮、只靠颜色区分的状态写 `Modifier.a11y(名称, selected / state)`；画得小的控件用 `Modifier.touchTarget { .. }` 扩大点击范围；读屏开没开看 `core.screenReader`；`scripts/preview.sh '页面 a11y'` 列出读屏能看到的内容 | [accessibility](guide/accessibility.md) |
| 网页 / H5 | `Router.openWeb(url, scene = WebScenes.X.id)`，嵌入用 `WebContainer`；给网页加方法写 `WebModule` 登记到本模块 `XxxGraph.webModules`，**不在打开时传回调**；域名权限在 `WebSites` | [web](modules/web.md) |
| 助手 | 业务模块写 `XxxSkill` 登记到本模块 `XxxGraph.skills`；会影响人身或财产的功能必须 `FunctionRisk.HIGH`；可打开的页面加在 `ui/assistant/AssistantSkills.kt` | [assistant](modules/assistant.md) |
| 消息 / 通知设置 | `graph.message.messages`（未读数）、`graph.message.notificationSettings`；新消息类型加在 `MessageType` | [business](modules/business.md) |
| 原生协议 | 每个 KR*Module 的方法 / 参数 / 返回 | [bridge](modules/bridge.md) |
| 原生页面 | `AppHost.call(api, json)` / `subscribe(topic)`；Android 可直接用 `AppRuntime.graph`；接口登记在 `NativeEndpoints` | [native-api](modules/native-api.md)、[native-page](guide/native-page.md) |
| 测试 | `CoreGraph.forTest()`、`MockHttpEngine`、`InMemoryKeyValueStore`、`FixedClock`、`FakeNativeChannel`、各能力 `Fake*` | |
