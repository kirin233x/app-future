# 原生桥接协议 `core.bridge`

共享层通过三端 `KR*Module` 调用原生能力。本文是**三端实现的唯一协议依据**，改协议时三端 + 本文一起改。

## 两条通道，同一批 Module
| 通道 | 什么时候用 | Kotlin | 原生 |
|---|---|---|---|
| Kuikly 通道 | 在 Kuikly 线程、有 Kuikly 页面 | `uikit/bridge/KuiklyChannel.kt`：通用 `ChannelModule(name)` → Kuikly `toNative` | Kuikly 渲染层按模块名找到 `KR*Module` |
| 宿主通道 | 原生页面调共享逻辑、App 启动时、没有 Kuikly 页面 | `NativeChannel` ← `HostChannel(NativeHost)` | 宿主直接实例化 `KR*Module` 调 `call`：Android `host/HostRuntime.kt`（`AndroidNativeHost`）、iOS `Host/KRNativeHost.m`（按类名反射）、鸿蒙 `kuikly/host/AppHost.ets`（经 N-API） |

`RoutingChannel` 按调用线程自动选择，业务代码无感。协议的 Kotlin 侧实现**只有一份**：`shared-core/.../bridge/ChannelServices.kt`（`NativeKeyValueStore`、`NativeHttpEngine`… 都基于 `NativeChannel` 接口），可以用 `FakeNativeChannel` 在 JVM 上单测协议。

## 协议文件
`shared-core/protocol/*.json` 定义了方法、字段、类型、单位、可空、默认值和错误码。改协议的顺序：改 json → `python3 tools/protocol/gen.py` → 改三端实现 → `python3 tools/check/rules.py`。
- 生成的内容：`core/bridge/protocol/` 的 Kotlin 类型、测试用的样例和假原生、本文里带「生成」标记的表格。不要手改。原生代码不生成，由检查核对方法名、参数类型、返回字段、错误码。
- 兼容：加可选字段不用升版本；删字段、改类型、加必填参数要升 `version`，三端一起改。App 和三端实现打在同一个包里，运行时不协商版本，版本号只用来提醒这是不兼容的改动。
- 必填字段缺失或类型不对时返回错误码 `protocol`，不用默认值顶替。
- 线程与回调见下面的通用约定；异步单次只认第一次回调，取消或超时后回调被释放。
- 20 个模块都有协议文件，新增模块没写会被 `rules.py` 报出来。检查只看源码里的写法：方法和事件名、参数按什么类型读、返回了哪些字段、有没有没登记的错误码；不能证明三端运行结果一样。
- 登记在 `android` / `ios` / `ohos` 里的是模块以外的实现文件，相对模块所在目录。
- 异步多次：收到不认识或字段不对的事件会变成 `Broken`。有终态的方法按失败结束，一直订阅的方法忽略这一条。

## 通用约定
- 模块名 = Kotlin `moduleName()` = Android `moduleExport` 注册名 = **iOS 类名** = 鸿蒙注册 Map 的 key。不能和 Kuikly 自带的模块重名（例如 `KRFileModule`、`KRNotifyModule`），否则 iOS 链接失败，`rules.py` 会检查。
- 参数：JSON 字符串。返回值 / 回调：字符串（JSON 文本或纯值）。
- 调用方式（`NativeChannel`）：

| 方式 | Kotlin | 原生返回 |
|---|---|---|
| 同步 | `callSync(module, method, json): String` | 方法直接 return 字符串 |
| 异步单次 | `suspend await(module, method, json): NativeResult` | 回调一次 `{ok:true, ...}` 或 `{ok:false, code, message}` |
| 异步多次 | `call(module, method, json) { event -> 是否终态 }`，返回取消函数 | 多次回调 `{event:"progress"|"complete"|"error", ...}` |
| 只发不收 | `post(module, method, json)` | 无回调 |

- 线程：Android 回调统一 post 到主线程；iOS 回调切主线程；鸿蒙 `syncMode()=true` 才能被同步调用，`false` 在 UI 线程执行。

## 注册位置
| 端 | 文件 |
|---|---|
| Kotlin | `core/bridge/NativeChannel.kt` → `NativeModuleNames.all`（Kuikly 页面由 `NativeModules.create()` 自动注册） |
| Android | `KuiklyRenderActivity.registerExternalModule` + `host/HostRuntime.kt` 的 `AndroidNativeHost.factories` |
| iOS | 自动发现（类名 = 模块名，继承 `KRBaseModule`，方法签名 `- (id)method:(NSDictionary *)args`）；宿主通道同样按类名反射 |
| 鸿蒙 | `kuikly/KuiklyViewDelegate.ets` → `getCustomRenderModuleCreatorRegisterMap`（宿主通道复用这张表） |

宿主通道下 Module 没有 Kuikly 上下文：Android 用 `appContext` / `hostActivity`（`ModuleSupport.kt`，取不到 Kuikly 的 context 时回落到 `HostRuntime`），鸿蒙用 `AppGlobal`。

<!-- 生成 KRKVModule -->
## KRKVModule（同步）
键值存储（MMKV），毫秒级。协议版本 1，来源 [KRKVModule.json](../../shared-core/protocol/KRKVModule.json)，由 `tools/protocol/gen.py` 生成。

| 方法 | 参数 | 返回 |
|---|---|---|
| get：按 type 读取；没有这个键或读不出来返回 default | `{id: string, key: string, type: string\|int\|long\|bool\|double, default: string}` | 值的字符串，bool 为 "1" / "0" |
| put | `{id: string, key: string, type: string\|int\|long\|bool\|double, value: string}` | "" |
| contains | `{id: string, key: string}` | "1" / "0" |
| remove | `{id: string, key: string}` | "" |
| keys | `{id: string}` | JSON 字符串数组 |
| clear | `{id: string}` | "" |

字段：`id` 哪个库，空 = 默认库。
<!-- 结束 KRKVModule -->

<!-- 生成 KRHttpModule -->
## KRHttpModule（异步多次、只发不收）
二进制内容都是 Base64。HTTP 4xx / 5xx 也是 complete，由共享层判断。协议版本 1，来源 [KRHttpModule.json](../../shared-core/protocol/KRHttpModule.json)，由 `tools/protocol/gen.py` 生成。

| 方法 | 参数 | 返回 |
|---|---|---|
| request | `{id: string, method: GET\|POST\|PUT\|DELETE\|PATCH\|HEAD, url: string, headers: object, timeout: long, bodyBase64?: string, multipart?: [{name: string, value?: string, filePath?: string, fileName?: string, contentType?: string}], downloadTo?: string, progress: bool, tls?: {certificates: array, pins: array, skipVerify: bool}, appendFrom?: long, stream: bool}` | `{event: progress, bytes: long, total?: long}`；`{event: headers, headers: object}`；`{event: chunk, bodyBase64: string}`；`{event: complete, status: int, headers: object, bodyBase64: string, savedPath?: string}`（终态）；`{event: error, code: timeout\|cancelled\|network\|io\|invalid\|tls, message?: string}`（终态）。code：`timeout` 超时、`cancelled` 已取消、`network` 连不上或中断、`io` 读写文件失败、`invalid` 地址或参数不合法（鸿蒙归入 network）、`tls` 证书不可信 |
| cancel | `{id: string}` | 不回调 |

字段：`id` 共享层生成，取消时用；`timeout` 秒；`multipart` 有它就是上传，每项带 `value` 或 `filePath`；`downloadTo` 有它就是下载，内容写进这个文件，不回传；`progress` 要不要进度事件；`tls` 这个域名的证书配置；`certificates` 在系统信任之外再信任的 PEM 证书；`pins` 公钥固定，`sha256/…`；`skipVerify` 不校验证书和域名，共享层只在调试包传；`appendFrom` 断点续传的起点，字节，和 `downloadTo` 一起用；`stream` 流式响应，分段回传；`total` 未知 -1。
<!-- 结束 KRHttpModule -->

`tls` 只对这次请求的域名生效：在系统信任之外再信任 `certificates`，并要求公钥在 `pins` 里；域名和有效期照常检查，不通过返回 `code: "tls"`。`skipVerify` 为 true 时不校验证书和域名，共享层只在调试包传，三端正式包也要忽略它或照常校验。
`stream` 为 true（流式响应）：先发 `{event:"headers", headers}`，每收到一段发 `{event:"chunk", bodyBase64}`，结束时 complete 的 bodyBase64 为空。
有 `appendFrom`（断点续传，和 downloadTo 一起用）：响应是 206 且 `Content-Range` 从这个位置开始就接着写，是 200 就清空重写，位置不一致返回 error；写之前发 headers 事件；失败、取消时**保留已写的内容**。
两者遇到非 2xx：不发 headers / chunk、不写文件，内容放在 complete 的 bodyBase64。鸿蒙要到结束才知道状态码，会照常发送和写入，由共享层丢弃。
请求头里的 `Accept-Encoding: gzip` 由原生网络库自动解压，`bodyBase64` 是解压后的内容。

<!-- 生成 KRFilesModule -->
## KRFilesModule（同步）
路径都是绝对路径。协议版本 1，来源 [KRFilesModule.json](../../shared-core/protocol/KRFilesModule.json)，由 `tools/protocol/gen.py` 生成。

| 方法 | 参数 | 返回 |
|---|---|---|
| cacheDir | `{}` | 绝对路径 |
| filesDir | `{}` | 绝对路径 |
| exists | `{path: string}` | "1" / "0" |
| readText | `{path: string}` | 文本，不存在时为空 |
| writeText：自动建父目录 | `{path: string, text: string, append: bool}` | "1" / "0" |
| delete：目录递归删除 | `{path: string}` | "1" / "0" |
| move：覆盖已有文件，自动建父目录 | `{path: string, to: string}` | "1" / "0" |
| size | `{path: string}` | 字节数，不存在 "-1" |
| list | `{path: string}` | 文件名的 JSON 数组，已排序 |
| mkdirs | `{path: string}` | "1" / "0" |
<!-- 结束 KRFilesModule -->

<!-- 生成 KRTrackerModule -->
## KRTrackerModule（只发不收）
转给宿主的 `TrackerAdapter`（见 [tracker.md](tracker.md)）；`crash` / `setCrashUserId` 转给 `CrashAdapter`（见 [crash.md](crash.md)，没接 SDK 时忽略）。协议版本 1，来源 [KRTrackerModule.json](../../shared-core/protocol/KRTrackerModule.json)，由 `tools/protocol/gen.py` 生成。

| 方法 | 参数 | 返回 |
|---|---|---|
| track | `{name: string, type: custom\|click\|exposure\|page_view\|page_leave, params: object, time: long}` | 不回调 |
| setUserId | `{userId: string}` | 不回调 |
| setCommonParams | `{params: object}` | 不回调 |
| flush | `{}` | 不回调 |
| crash：共享层捕获的异常转给崩溃 SDK，已脱敏，用户同意隐私协议后才调用 | `{kind: fatal\|non_fatal\|anr, type: string, message: string, stack: string, context: object, time: long}` | 不回调 |
| setCrashUserId：哈希后的用户 id | `{userId: string}` | 不回调 |

差异：`crash.time` Android 不使用（SDK 自己记时间）；`crash.time` iOS 不使用（SDK 自己记时间）；`crash.time` 鸿蒙 不使用（SDK 自己记时间）。

字段：`time` 毫秒时间戳；`userId` 空 = 登出。
<!-- 结束 KRTrackerModule -->

<!-- 生成 KRPermissionModule -->
## KRPermissionModule（异步单次、只发不收）
协议版本 1，来源 [KRPermissionModule.json](../../shared-core/protocol/KRPermissionModule.json)，由 `tools/protocol/gen.py` 生成。

| 方法 | 参数 | 返回 |
|---|---|---|
| status | `{permission: camera\|microphone\|location\|photos\|notifications}` | `{ok: true, status: granted\|denied\|permanently_denied\|not_determined\|restricted}` |
| request：弹系统授权框，已经决定过的直接返回结果 | `{permission: camera\|microphone\|location\|photos\|notifications}` | `{ok: true, status: granted\|denied\|permanently_denied\|not_determined\|restricted}` |
| openSettings | `{}` | 不回调 |
<!-- 结束 KRPermissionModule -->

<!-- 生成 KRLocationModule -->
## KRLocationModule（异步单次）
单次定位，返回 WGS84。权限由共享层先申请。协议版本 1，来源 [KRLocationModule.json](../../shared-core/protocol/KRLocationModule.json)，由 `tools/protocol/gen.py` 生成。

| 方法 | 参数 | 返回 |
|---|---|---|
| current | `{accuracy: high\|balanced\|low, timeoutMs: long, maxCacheAgeMs: long}` | `{ok: true, latitude: double, longitude: double, accuracy?: double, altitude?: double, speed?: double, time?: long}` 或 `{ok: false, code, message}`，code：`timeout` 超时且没有可用的缓存位置、`unavailable` 系统定位服务出错、`disabled` 系统定位开关关着、`denied` 没有权限 |

字段：`timeoutMs` 毫秒，原生自己计时；共享层再多等 3 秒兜底；`maxCacheAgeMs` 毫秒，可以用多久以内的缓存位置，0 = 必须重新定位；`latitude` 度；`longitude` 度；`accuracy` 米，未知 -1；`altitude` 米；`speed` 米/秒；`time` 定位时刻，毫秒时间戳。
<!-- 结束 KRLocationModule -->

<!-- 生成 KRCryptoModule -->
## KRCryptoModule（同步）
二进制内容都是 Base64。GCM 的密文后面带 16 字节 tag，三端一致。失败返回 `{ok:false, message}`。协议版本 1，来源 [KRCryptoModule.json](../../shared-core/protocol/KRCryptoModule.json)，由 `tools/protocol/gen.py` 生成。

| 方法 | 参数 | 返回 |
|---|---|---|
| aesEncrypt | `{mode: gcm\|cbc, key: string, iv: string, data: string}` | `{ok:true, data}` |
| aesDecrypt | `{mode: gcm\|cbc, key: string, iv: string, data: string}` | `{ok:true, data}` |
| rsaEncrypt：RSA/ECB/PKCS1Padding | `{spki: string, pkcs1: string, data: string}` | `{ok:true, data}` |
| randomBytes | `{size: int}` | `{ok:true, data}` |

差异：`rsaEncrypt.spki` iOS 不使用（系统只认 pkcs1）；`rsaEncrypt.pkcs1` Android 不使用（用 spki）；`rsaEncrypt.pkcs1` 鸿蒙 不使用（用 spki）。

字段：`spki` X.509 公钥；`pkcs1` 同一个公钥的 PKCS#1 格式；`size` 字节数。
<!-- 结束 KRCryptoModule -->

<!-- 生成 KRSystemModule -->
## KRSystemModule（只发不收、异步单次、异步多次）
异步单次的方法共享层等 5 秒。协议版本 1，来源 [KRSystemModule.json](../../shared-core/protocol/KRSystemModule.json)，由 `tools/protocol/gen.py` 生成。

| 方法 | 参数 | 返回 |
|---|---|---|
| setStatusBarStyle | `{darkContent: bool}` | 不回调 |
| openAppSettings | `{}` | 不回调 |
| copyToClipboard | `{text: string}` | 不回调 |
| navigate：页面栈指令，每种 op 用哪些字段见[页面栈协议](#页面栈协议) | `{op: push\|replace\|back\|backTo\|main, seq: int, id?: string, page?: string, params?: object, transition?: slide\|bottom\|fade\|none, delta?: int, from?: string, target?: string}` | 不回调 |
| log：宿主通道下的日志落地（Logcat / NSLog / hilog），内容已脱敏 | `{level: verbose\|debug\|info\|warn\|error, tag: string, message: string}` | 不回调 |
| dial：打开拨号盘，不直接拨出，不要权限 | `{phone: string}` | 不回调 |
| setKeepScreenOn | `{on: bool}` | 不回调 |
| setSecureScreen：禁止截屏；iOS 只能在切到后台时遮住画面 | `{on: bool}` | 不回调 |
| setBrightness | `{value: double}` | 不回调 |
| setOrientation：大屏上系统可能忽略 | `{orientation: auto\|landscape\|portrait}` | 不回调 |
| vibrate：触感反馈 | `{type: light\|medium\|heavy\|success\|warning\|error\|selection}` | 不回调 |
| openUrl：http(s) 用浏览器，其他 scheme 交给系统（地图、电话） | `{url: string}` | `{ok: true, opened: bool}` |
| canOpenUrl：有没有装能处理这个 scheme 的 App；要登记在 Android `<queries>`、iOS `LSApplicationQueriesSchemes`、鸿蒙 `querySchemes` | `{url: string}` | `{ok: true, can: bool}` |
| networkType | `{}` | `{ok: true, type: wifi\|cellular\|ethernet\|none\|unknown}` |
| initSdk：初始化完成后回调，由启动任务调用，见 [startup](startup.md) | `{id: string}` | `{ok: true}` 或 `{ok: false, code, message}`，code：`unsupported` 没有接入、`failed` 系统返回失败 |
| setShortcuts：长按桌面图标的菜单，整组替换 | `{items: [{id: string, title: string, link: string}]}` | `{ok: true}` 或 `{ok: false, code, message}`，code：`unsupported` 这一端或当前桌面不支持、`failed` 系统返回失败 |
| canPinShortcut：iOS、鸿蒙恒为 false | `{}` | `{ok: true, can: bool}` |
| pinShortcut：系统确认框弹出就算成功 | `{id: string, title: string, link: string}` | `{ok: true}` 或 `{ok: false, code, message}`，code：`unsupported` 这一端或当前桌面不支持、`failed` 系统返回失败 |
| observe：第一次带全部状态，之后只带变化的 | `{}` | `{event: progress, network?: wifi\|cellular\|ethernet\|none\|unknown, dark?: 1\|0, language?: string, fontScale?: string, reduceMotion?: 1\|0, screenReader?: 1\|0, foreground?: 1\|0, memory?: low\|critical}` |
| cancelObserve | `{}` | 不回调 |

差异：`setShortcuts.items` 鸿蒙 不使用（快捷方式只能写在工程里，返回 unsupported）；`setShortcuts.title` 鸿蒙 不使用（同 items）；`setShortcuts.link` 鸿蒙 不使用（同 items）；`pinShortcut.title` iOS 不使用（返回 unsupported）；`pinShortcut.title` 鸿蒙 不使用（返回 unsupported）；`pinShortcut.link` iOS 不使用（返回 unsupported）；`pinShortcut.link` 鸿蒙 不使用（返回 unsupported）；`observe.reduceMotion` 鸿蒙 不使用（系统不提供）。

字段：`seq` 递增序号；`value` 0–1，-1 恢复系统亮度；`id` 见 `NativeSdks`；`language` BCP-47；`screenReader` 读屏（TalkBack、旁白、屏幕朗读）开着没有；`memory` 是事件不是状态，每次收到系统提醒都推一条，不去重。
<!-- 结束 KRSystemModule -->

`observe` 进程内只有共享层一个订阅者，再次调用会替换前一个；主线程回调。事件名必须是 `progress`：鸿蒙宿主通道收到其它事件会当成终态并释放回调。

### 页面栈协议
`navigate` 是全部页面跳转的唯一落点，三端各由一个 `PageStack` 执行。每条带递增的 `seq`；`id` 由共享层生成，标识一个页面实例。

| op | 字段 | 宿主行为 |
|---|---|---|
| push / replace | `id, page, params, transition: slide\|bottom\|fade\|none` | 打开 / 替换栈顶。`native/app_settings` 打开系统设置、不入栈（replace 时关闭当前页） |
| back | `delta, from?` | 退 `delta` 级，最多退到栈底；`from`（发起时的栈顶）已不在栈里则忽略 |
| backTo | `target` | 退到该 id；不在栈里则忽略 |
| main | `id, page` | 栈里有主页则退到它；没有则用 `id` 新建并清掉其余 |

- 多级返回一次完成，中间页不能显示出来；返回播放栈顶页面打开时的反向转场。
- 宿主在三个时机调 `AppHost.call("router.sync", {ack, entries:[{id, page}]})`（栈底在前）：主页创建后、每条指令执行后（栈没变也要）、用户手势 / 返回键 / 原生代码关闭页面后。`ack` 是最后处理的 `seq`。
- 共享层的当前栈 = 最近一次回报 + 还没 ack 的指令。

<!-- 生成 KRMediaModule -->
## KRMediaModule（异步单次）
图片压缩成 JPEG 并按 EXIF 转正，视频不压缩，都写到 App 缓存目录。详见 [media](media.md)。协议版本 1，来源 [KRMediaModule.json](../../shared-core/protocol/KRMediaModule.json)，由 `tools/protocol/gen.py` 生成。

| 方法 | 参数 | 返回 |
|---|---|---|
| pickImages | `{source: album\|camera, maxCount: int, maxSide: int, quality: int}` | `{ok: true, images: [{path: string, width?: int, height?: int, size?: long, mimeType?: string}]}` 或 `{ok: false, code, message}`，code：`cancelled` 用户取消、`unavailable` 没有相机、相册应用或页面未就绪、`io` 读写失败 |
| pickVideos | `{source: album\|camera, maxCount: int, maxBytes: long, maxSeconds: int}` | `{ok: true, videos: [{path: string, cover?: string, width?: int, height?: int, durationMs?: long, size?: long, mimeType?: string}]}` 或 `{ok: false, code, message}`，code：`cancelled` 用户取消、`unavailable` 没有相机、相册应用或页面未就绪、`io` 读写失败、`too_large` 视频太大 |
| saveToAlbum：保存一张图片 | `{path: string}` | `{ok: true}` 或 `{ok: false, code, message}`，code：`cancelled` 用户取消、`denied` 没有相册权限、`unavailable` 页面未就绪、`io` 读写失败 |
| albums：直接读相册，要先有相册权限。鸿蒙不支持，固定返回 unsupported | `{kinds: image\|video\|all}` | `{ok: true, albums: [{id: string, name: string, count: int, cover?: string}], limited?: bool}` 或 `{ok: false, code, message}`，code：`unsupported` 系统不支持、`denied` 没有相册权限、`io` 读取失败 |
| albumItems：相册里的内容，新的在前 | `{album: string, kinds: image\|video\|all, offset: int, limit: int}` | `{ok: true, items: [{id: string, uri: string, video: bool, durationMs?: long, size?: long}]}` 或 `{ok: false, code, message}`，code：`unsupported` 系统不支持、`denied` 没有相册权限、`io` 读取失败 |
| exportItem：复制一个到缓存目录 `picked/`：照片压缩转正，视频原样。iOS 会先从 iCloud 下载 | `{id: string, maxSide: int, quality: int, maxBytes: long}` | `{ok: true, path: string, cover?: string, width?: int, height?: int, durationMs?: long, size?: long, mimeType?: string}` 或 `{ok: false, code, message}`，code：`unsupported` 系统不支持、`io` 读取失败或已被删除、`too_large` 视频太大 |
| chooseMore：只允许了一部分照片时，再弹一次系统的选择框，关掉后回调 | `{}` | `{ok: true}` 或 `{ok: false, code, message}`，code：`unsupported` 系统不支持、`unavailable` 页面未就绪 |

字段：`maxSide` 长边像素上限；`quality` JPEG 质量 1–100；`path` App 缓存目录 `picked/` 里的文件；`width` 像素，已按方向转正；`maxBytes` 有一个超过就返回 too_large，不留文件；`maxSeconds` 只限制拍摄时长；`cover` 第一帧，取不到时为空；`id` 空 = 全部，排在第一个；`name` 「全部」不给名字，由界面显示；`cover` 最新一张的地址；`limited` 用户只允许看一部分；`uri` 缩略图地址，交给图片组件显示：Android `content://`，iOS `ph://`；`size` iOS 取不到，为 0；`maxBytes` 只限制视频；`cover` 视频第一帧。
<!-- 结束 KRMediaModule -->

<!-- 生成 KRBiometricModule -->
## KRBiometricModule（异步单次）
详见 [biometric](biometric.md)。协议版本 1，来源 [KRBiometricModule.json](../../shared-core/protocol/KRBiometricModule.json)，由 `tools/protocol/gen.py` 生成。

| 方法 | 参数 | 返回 |
|---|---|---|
| availability | `{}` | `{ok: true, available: bool, type: fingerprint\|face\|none, reason?: string}` |
| authenticate | `{reason: string}` | `{ok: true}` 或 `{ok: false, code, message}`，code：`cancelled` 用户取消、`failed` 验证没通过、`locked` 错误次数过多被系统锁定、`not_available` 没有硬件或没有录入、`error` 其他错误 |

字段：`reason` 用不了的原因；`reason` 显示在系统验证框上。
<!-- 结束 KRBiometricModule -->

<!-- 生成 KRSecureModule -->
## KRSecureModule（同步）
值按 UTF-8 文本存取。详见 [secure](secure.md)。协议版本 1，来源 [KRSecureModule.json](../../shared-core/protocol/KRSecureModule.json)，由 `tools/protocol/gen.py` 生成。

| 方法 | 参数 | 返回 |
|---|---|---|
| get | `{key: string}` | `{ok:true, value}`；不存在或解不开 `{ok:false, code:"missing"}` |
| put | `{key: string, value: string}` | `{ok:true}` 或 `{ok:false, code, message}`，code 各端不同：Android `io` / `keystore`，iOS `keychain`，鸿蒙 `asset` |
| remove | `{key: string}` | `{ok:true}` |
| clear | `{}` | `{ok:true}` |
<!-- 结束 KRSecureModule -->

<!-- 生成 KRPushModule -->
## KRPushModule（异步单次、只发不收）
点击通知由宿主直接交给页面栈的 `openLink(link, "push")`，不回到这里。Kuikly 自带 `KRNotifyModule`，所以不叫那个名字。详见 [notify](notify.md)。协议版本 1，来源 [KRPushModule.json](../../shared-core/protocol/KRPushModule.json)，由 `tools/protocol/gen.py` 生成。

| 方法 | 参数 | 返回 |
|---|---|---|
| register | `{}` | `{ok: true, provider: string, token: string}` 或 `{ok: false, code, message}`，code：`not_configured` 没有接入推送 SDK、`failed` 获取失败 |
| show | `{id: string, title: string, body: string, channel: vehicle\|service\|marketing\|progress, link?: string, progress?: int}` | 不回调 |
| cancel | `{id: string}` | 不回调 |
| cancelAll | `{}` | 不回调 |
| setBadge | `{count: int}` | 不回调 |

差异：`show.progress` iOS 不使用（只显示文字，也不自动消失）；`setBadge.count` Android 不使用（系统没有统一的角标接口）。

字段：`progress` 0–100；带上时静默更新、不能划走，30 分钟没更新自动消失。
<!-- 结束 KRPushModule -->

<!-- 生成 KRScanModule -->
## KRScanModule（异步单次）
相机权限由共享层先申请。详见 [scan](scan.md)。协议版本 1，来源 [KRScanModule.json](../../shared-core/protocol/KRScanModule.json)，由 `tools/protocol/gen.py` 生成。

| 方法 | 参数 | 返回 |
|---|---|---|
| scan | `{}` | `{ok: true, text: string}` 或 `{ok: false, code, message}`，code：`cancelled` 用户取消、`unavailable` 相机不可用或页面未就绪、`error` 其他错误 |
<!-- 结束 KRScanModule -->

<!-- 生成 KRSocketModule -->
## KRSocketModule（异步多次、只发不收）
WebSocket。连接按 id 存在进程级的表里：`send` / `close` 可能来自另一条通道的 Module 实例。详见 [socket](socket.md)。协议版本 1，来源 [KRSocketModule.json](../../shared-core/protocol/KRSocketModule.json)，由 `tools/protocol/gen.py` 生成。

| 方法 | 参数 | 返回 |
|---|---|---|
| open | `{id: string, url: string, headers: object}` | `{event: progress, type: open}`；`{event: progress, type: text, text: string}`；`{event: complete, code: int, reason?: string}`（终态）；`{event: error, message?: string}`（终态） |
| send | `{id: string, text: string}` | 不回调 |
| close | `{id: string}` | 不回调 |

字段：`id` 共享层生成的连接 id；`code` WebSocket 关闭码。
<!-- 结束 KRSocketModule -->

<!-- 生成 KRDatabaseModule -->
## KRDatabaseModule（异步单次）
同一个库按到达顺序串行执行。详见 [database](database.md)。协议版本 1，来源 [KRDatabaseModule.json](../../shared-core/protocol/KRDatabaseModule.json)，由 `tools/protocol/gen.py` 生成。

| 方法 | 参数 | 返回 |
|---|---|---|
| query | `{db: string, sql: string, args: array}` | `{ok: true, rows: array}` 或 `{ok: false, code, message}`，code：`sql` 语句或参数有错 |
| batch：一个事务，失败整体回滚 | `{db: string, statements: [{sql: string, args: array}]}` | `{ok: true}` 或 `{ok: false, code, message}`，code：`sql` 语句或参数有错 |

字段：`db` 只能用字母、数字、下划线、横线；`args` 字符串、数字或 null，按类型绑定；`rows` 每行是 `{列名: 值}`。
<!-- 结束 KRDatabaseModule -->

<!-- 生成 KRStorageModule -->
## KRStorageModule（异步单次）
单位字节。遍历目录必须在后台线程。详见 [storage](storage.md)。协议版本 1，来源 [KRStorageModule.json](../../shared-core/protocol/KRStorageModule.json)，由 `tools/protocol/gen.py` 生成。

| 方法 | 参数 | 返回 |
|---|---|---|
| usage | `{dirs: array}` | `{ok: true, image: long, web: long, dirs: array, app: long, free: long, total: long}` 或 `{ok: false, code, message}`，code：`io` 读写失败 |
| clean：清空目录里的内容，保留目录 | `{dirs: array, olderThanMs: long, image: bool, web: bool}` | `{ok: true}` 或 `{ok: false, code, message}`，code：`io` 读写失败 |

字段：`dirs` 绝对路径；`dirs` 和参数一一对应；`app` App 的全部数据，不含安装包；`free` 手机剩余空间；`olderThanMs` 大于 0 时只删这么久没改过的。
<!-- 结束 KRStorageModule -->

<!-- 生成 KRAudioModule -->
## KRAudioModule（异步单次、只发不收）
录音和播放是进程级的，各只有一路，不属于某个 Module 实例。进度靠定时查询。详见 [audio](audio.md)。协议版本 1，来源 [KRAudioModule.json](../../shared-core/protocol/KRAudioModule.json)，由 `tools/protocol/gen.py` 生成。

| 方法 | 参数 | 返回 |
|---|---|---|
| recordStart | `{path: string}` | `{ok: true}` 或 `{ok: false, code, message}`，code：`failed` 无法录音或播放、`unsupported` 这一端没有这个方法 |
| recordStatus | `{}` | `{ok: true, ms: long, db?: double}` 或 `{ok: false, code, message}`，code：`interrupted` 录音被打断 |
| recordStop | `{}` | `{ok: true, ms: long, size: long}` 或 `{ok: false, code, message}`，code：`idle` 没有在录音、`too_short` 录音太短，没有文件 |
| recordCancel：停止并删掉文件 | `{}` | 不回调 |
| playStart：出声后才回调；先停掉正在播的 | `{source: string}` | `{ok: true}` 或 `{ok: false, code, message}`，code：`failed` 无法播放 |
| playStatus | `{}` | `{ok: true, state: playing\|paused\|ended, ms: long, durationMs: long}` 或 `{ok: false, code, message}`，code：`idle` 没有在播放 |
| playPause | `{}` | 不回调 |
| playResume | `{}` | 不回调 |
| playSeek | `{ms: long}` | 不回调 |
| playStop | `{}` | 不回调 |

字段：`path` 要写的 .m4a 文件，目录不存在时原生创建；`ms` 已录时长或播放位置，毫秒；`db` 上次查询以来的最大音量，分贝，0 最大；`size` 字节；`source` 本地路径或 http(s) 地址。
<!-- 结束 KRAudioModule -->

<!-- 生成 KRShareModule -->
## KRShareModule（异步单次）
渠道 id 见共享层 `ShareChannel`；`im`、`copy_link`、`save_image` 在共享层处理，不传到原生。详见 [share](share.md)。协议版本 1，来源 [KRShareModule.json](../../shared-core/protocol/KRShareModule.json)，由 `tools/protocol/gen.py` 生成。

| 方法 | 参数 | 返回 |
|---|---|---|
| channels | `{}` | `{ok: true, channels: array}` |
| share | `{channel: string, type: link\|image, image: string, title: string, description?: string, url?: string}` | `{ok: true}` 或 `{ok: false, code, message}`，code：`unsupported` 没有接入这个渠道、`cancelled` 用户取消、`failed` 其他错误 |

差异：`share.description` iOS 不使用（系统分享面板只收标题和链接）。

字段：`channels` 接了 SDK 并且装了对应 App 的，一定有 system；`image` 链接的缩略图地址（可以为空），或图片的本地路径。
<!-- 结束 KRShareModule -->

<!-- 生成 KRDeviceKeyModule -->
## KRDeviceKeyModule（异步单次、只发不收）
私钥必须在系统安全硬件里，每次签名都要验证指纹或面容。详见 [verify](verify.md)。协议版本 1，来源 [KRDeviceKeyModule.json](../../shared-core/protocol/KRDeviceKeyModule.json)，由 `tools/protocol/gen.py` 生成。

| 方法 | 参数 | 返回 |
|---|---|---|
| create：同名的会被替换 | `{alias: string}` | `{ok: true, publicKey: string}` 或 `{ok: false, code, message}`，code：`not_available` 没有录入指纹或面容、`error` 其他错误 |
| sign：弹出验证后签名 | `{alias: string, data: string, reason: string}` | `{ok: true, signature: string}` 或 `{ok: false, code, message}`，code：`cancelled` 用户取消、`failed` 验证没通过、`locked` 错误次数过多被系统锁定、`not_available` 没有硬件或没有录入、`error` 其他错误、`key_lost` 密钥不存在或因指纹变化作废 |
| remove | `{alias: string}` | 不回调 |

字段：`publicKey` X.509 SubjectPublicKeyInfo 的 Base64；`data` 要签名的内容；`reason` 显示在系统验证框上；`signature` SHA256withECDSA，DER 的 Base64。
<!-- 结束 KRDeviceKeyModule -->

<!-- 生成 KRWidgetModule -->
## KRWidgetModule（只发不收）
保存内容并刷新桌面上的小组件，没添加时只保存。文字已按当前语言拼好，原生不做判断。详见 [widget](widget.md)。协议版本 1，来源 [KRWidgetModule.json](../../shared-core/protocol/KRWidgetModule.json)，由 `tools/protocol/gen.py` 生成。

| 方法 | 参数 | 返回 |
|---|---|---|
| update | `{id: string, title: string, value: string, unit: string, progress: int, progressText: string, status: string, footer: string, hint: string, link: string}` | 不回调 |

字段：`id` 小组件名，现在只有 `vehicle`；`title` 为空时只居中显示 `hint`；`progress` 0–100，-1 不显示；`link` 点击打开的链接。
<!-- 结束 KRWidgetModule -->

## 崩溃文件
原生侧把崩溃写成 `filesDir/crash/<毫秒>-<随机>.json`，共享层启动时导入并删除：
`{source: android|ios|ohos|kuikly, kind: FATAL|NON_FATAL|ANR, type, message, stack, time(毫秒)}`。
进程没有退出的异常（Kuikly 页面），写完再调 `AppHost.call("crash.import")` 立即导入。`filesDir` 必须与 `KRFilesModule.filesDir` 相同。脱敏、合并、上报都在共享层，原生只管写。

## 宿主 → 共享层：配置
- 宿主打开每个 Kuikly 页面时注入 pageData：`apiBaseUrl`、`useMockApi`、`realApis`（仍走真接口的业务，逗号分隔）、`debug`、`deviceModel`、`versionCode`、`brand`、`channel`、`isDarkMode`、`language`（系统语言，BCP-47）、`fontScale`（系统字号倍率）、`llmBaseUrl`、`llmApiKey`、`llmModel`。
- App 启动时 `AppHost.start(host, configJson)` 的配置是同一套键，再加 `platform`、`osVersion`、`appVersion`、`screenWidth`、`screenHeight`、`processStartMs`（进程启动时刻，统计冷启动）（Android `HostRuntime.globalConfig`、iOS `AppPageData.runtimeConfigJSON`、鸿蒙 `AppPageData.runtimeConfig`）。
- 新增全局配置：三端宿主 + `AppRuntime.appConfigFrom` + `AppConfig` 一起改。

## 宿主通道接口（`NativeHost`）
| 方法 | 说明 |
|---|---|
| `call(module, method, params, callback?) : String` | 调对应 `KR*Module.call`；同步方法直接返回字符串，异步方法通过 callback 回传（可多次，如 HTTP 进度） |
| `runOnMain(task)` | 把任务**异步** post 到主线程（共享层协程调度器，不能就地执行） |

原生页面调共享逻辑的 JSON 接口见 [native-api.md](native-api.md)。

## 新增 Module
见 [../guide/add-native-capability.md](../guide/add-native-capability.md)。
