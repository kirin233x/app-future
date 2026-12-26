# 原生桥接协议 `core.bridge`

共享层通过三端 `KR*Module` 调用原生能力。本文是**三端实现的唯一协议依据**，改协议时三端 + 本文一起改。

## 两条通道，同一批 Module
| 通道 | 什么时候用 | Kotlin | 原生 |
|---|---|---|---|
| Kuikly 通道 | 在 Kuikly 线程、有 Kuikly 页面 | `uikit/bridge/KuiklyChannel.kt`：通用 `ChannelModule(name)` → Kuikly `toNative` | Kuikly 渲染层按模块名找到 `KR*Module` |
| 宿主通道 | 原生页面调共享逻辑、App 启动时、没有 Kuikly 页面 | `NativeChannel` ← `HostChannel(NativeHost)` | 宿主直接实例化 `KR*Module` 调 `call`：Android `host/HostRuntime.kt`（`AndroidNativeHost`）、iOS `Host/KRNativeHost.m`（按类名反射）、鸿蒙 `kuikly/host/AppHost.ets`（经 N-API） |

`RoutingChannel` 按调用线程自动选择，业务代码无感。协议的 Kotlin 侧实现**只有一份**：`shared-core/.../bridge/ChannelServices.kt`（`NativeKeyValueStore`、`NativeHttpEngine`… 都基于 `NativeChannel` 接口），可以用 `FakeNativeChannel` 在 JVM 上单测协议。

## 通用约定
- 模块名 = Kotlin `moduleName()` = Android `moduleExport` 注册名 = **iOS 类名** = 鸿蒙注册 Map 的 key。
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

## KRKVModule（同步）
| 方法 | 参数 | 返回 |
|---|---|---|
| get | `{id, key, type: string|int|long|bool|double, default}` | 值的字符串（bool 为 "1"/"0"） |
| put | `{id, key, type, value}` | "" |
| contains | `{id, key}` | "1"/"0" |
| remove / clear | `{id, key}` / `{id}` | "" |
| keys | `{id}` | JSON 数组 |

## KRHttpModule
| 方法 | 方式 | 参数 |
|---|---|---|
| request | 异步多次 | `{id, method, url, headers:{}, timeout(秒), bodyBase64?, multipart?:[{name, value} | {name, filePath, fileName, contentType}], downloadTo?, progress:bool, tls?:{certificates:[PEM], pins:["sha256/…"], skipVerify:bool}, appendFrom?, stream:bool}` |
| cancel | 只发不收 | `{id}` |

事件：`{event:"progress", bytes, total}`（total 未知 -1）· `{event:"complete", status, headers:{}, bodyBase64, savedPath?}` · `{event:"error", code: timeout|cancelled|network|io|invalid|tls, message}`。
multipart 非空 = 上传；downloadTo 非空 = 下载（响应体写文件、不回传）。HTTP 4xx/5xx 也是 complete（由共享层判断）。
`tls` 只对这次请求的域名生效：在系统信任之外再信任 `certificates`，并要求公钥在 `pins` 里；域名和有效期照常检查，不通过返回 `code: "tls"`。`skipVerify` 为 true 时不校验证书和域名，共享层只在调试包传，三端正式包也要忽略它或照常校验。
`stream` 为 true（流式响应）：先发 `{event:"headers", headers}`，每收到一段发 `{event:"chunk", bodyBase64}`，结束时 complete 的 bodyBase64 为空。
有 `appendFrom`（断点续传，和 downloadTo 一起用）：响应是 206 且 `Content-Range` 从这个位置开始就接着写，是 200 就清空重写，位置不一致返回 error；写之前发 headers 事件；失败、取消时**保留已写的内容**。
两者遇到非 2xx：不发 headers / chunk、不写文件，内容放在 complete 的 bodyBase64。鸿蒙要到结束才知道状态码，会照常发送和写入，由共享层丢弃。
请求头里的 `Accept-Encoding: gzip` 由原生网络库自动解压，`bodyBase64` 是解压后的内容。

## KRFileModule（同步）
| 方法 | 参数 | 返回 |
|---|---|---|
| cacheDir / filesDir | — | 绝对路径 |
| exists | `{path}` | "1"/"0" |
| readText | `{path}` | 文本（不存在 ""） |
| writeText | `{path, text, append}` | "1"/"0"，自动建父目录 |
| delete | `{path}` | "1"/"0"，目录递归 |
| move | `{path, to}` | "1"/"0"，覆盖已有文件，自动建父目录 |
| size | `{path}` | 字节数，不存在 "-1" |
| list | `{path}` | JSON 数组（文件名，已排序） |
| mkdirs | `{path}` | "1"/"0" |

## KRTrackerModule（只发不收）
| 方法 | 参数 |
|---|---|
| track | `{name, type: custom|click|exposure|page_view|page_leave, params:{}, time}` |
| setUserId | `{userId}`（"" = 登出） |
| setCommonParams | `{params:{}}` |
| flush | `{}` |
| crash | `{kind: FATAL\|NON_FATAL\|ANR, type, message, stack, context:{}, time}`：共享层捕获的异常转给崩溃 SDK，已脱敏，用户同意隐私协议后才调用 |
| setCrashUserId | `{userId}`：哈希后的用户 id（"" = 登出） |

原生转给 `TrackerAdapter`（见 [tracker.md](tracker.md)）；`crash` / `setCrashUserId` 转给 `CrashAdapter`（见 [crash.md](crash.md)，没接 SDK 时忽略）。

## KRPermissionModule（异步单次）
| 方法 | 参数 | 回调 |
|---|---|---|
| status | `{permission: camera|microphone|location|photos|notifications}` | `{ok:true, status}` |
| request | 同上 | `{ok:true, status}` |
| openSettings | `{}` | 无 |

status：`granted` / `denied` / `permanently_denied` / `not_determined` / `restricted`。

## KRLocationModule（异步单次）
| 方法 | 参数 | 回调 |
|---|---|---|
| current | `{accuracy: high|balanced|low, timeoutMs, maxCacheAgeMs}` | `{ok:true, latitude, longitude, accuracy, altitude, speed, time}`（WGS84）或 `{ok:false, code: timeout|unavailable|disabled|denied, message}` |

## KRCryptoModule（同步，返回 JSON 字符串）
| 方法 | 参数 | 返回 |
|---|---|---|
| aesEncrypt / aesDecrypt | `{mode: gcm|cbc, key, iv, data}`（Base64） | `{ok, data}`；GCM 数据 = 密文 ‖ 16 字节 tag |
| rsaEncrypt | `{spki, pkcs1, data}` | `{ok, data}`；iOS 用 pkcs1，其余用 spki |
| randomBytes | `{size}` | `{ok, data}` |

失败：`{ok:false, message}`。

## KRSystemModule（只发不收 + 少量异步）
| 方法 | 参数 |
|---|---|
| setStatusBarStyle | `{darkContent: bool}` |
| openAppSettings | `{}` |
| copyToClipboard | `{text}` |
| navigate | 页面栈指令，见[页面栈协议](#页面栈协议) |
| log | `{level: verbose\|debug\|info\|warn\|error, tag, message}`：宿主通道下的日志落地（Logcat / NSLog / hilog），message 已脱敏 |
| dial | `{phone}`：打开拨号盘（不直接拨出，无需权限） |
| setKeepScreenOn | `{on: bool}` |
| setSecureScreen | `{on: bool}`：禁止截屏；iOS 只能在切到后台时遮住画面 |
| setBrightness | `{value: 0..1}`，`-1` 恢复系统亮度 |
| setOrientation | `{orientation: auto\|landscape\|portrait}`；大屏上系统可能忽略 |
| vibrate | `{type: light\|medium\|heavy\|success\|warning\|error\|selection}`：触感反馈 |

异步单次（`await`，5 秒超时）：
| 方法 | 参数 | 回调 |
|---|---|---|
| openUrl | `{url}` | `{ok:true, opened: bool}`：http(s) 用浏览器，其他 scheme 交给系统（地图、电话） |
| canOpenUrl | `{url}` | `{ok:true, can: bool}`：是否装了能处理该 scheme 的 App（Android `<queries>`、iOS `LSApplicationQueriesSchemes`、鸿蒙 `querySchemes` 要登记） |
| setShortcuts | `{items: [{id, title, link}]}` | `{ok:true}` 或 `{ok:false, code: unsupported\|failed, message}`：长按桌面图标的菜单，整组替换；鸿蒙返回 `unsupported` |
| initSdk | `{id}` | `{ok:true}`（初始化完成）或 `{ok:false, code: unsupported\|failed, message}`：由启动任务调用，id 见 `NativeSdks`（[startup](startup.md)） |
| canPinShortcut | `{}` | `{ok:true, can: bool}`：iOS、鸿蒙恒为 false |
| pinShortcut | `{id, title, link}` | `{ok:true}`（系统确认框已弹出）或 `{ok:false, code: unsupported, message}` |
| networkType | `{}` | `{ok:true, type: wifi\|cellular\|ethernet\|none\|unknown}` |

异步多次：
| 方法 | 参数 | 回调 |
|---|---|---|
| observe | `{}` | `{event:"progress", network?, dark?: "1"\|"0", language?: BCP-47, fontScale?, reduceMotion?: "1"\|"0", foreground?: "1"\|"0"}`（后两项系统不提供时可不带，鸿蒙没有 reduceMotion）：第一次带全部字段，之后只带变化的 |
| cancelObserve | `{}` | 无 |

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

## KRMediaModule（异步单次）
| 方法 | 参数 | 回调 |
|---|---|---|
| pickImages | `{source: album\|camera, maxCount, maxSide, quality}` | `{ok:true, images:[{path, width, height, size, mimeType}]}`；取消 `{ok:false, code:"cancelled"}`；失败 `{ok:false, code, message}` |
| pickVideos | `{source: album\|camera, maxCount, maxBytes, maxSeconds}` | `{ok:true, videos:[{path, cover, width, height, durationMs, size, mimeType}]}`；取消 `cancelled`；有一个超过 `maxBytes` 就返回 `too_large`，不留文件 |
| saveToAlbum | `{path}` | `{ok:true}`；`{ok:false, code: cancelled\|denied\|io, message}` |

图片已压缩为 JPEG 写到 App 缓存目录（`picked/`），已按 EXIF 方向转正。详见 [media](media.md)。

## KRBiometricModule（异步单次）
| 方法 | 参数 | 回调 |
|---|---|---|
| availability | `{}` | `{ok:true, available: bool, type: fingerprint\|face\|none, reason?}` |
| authenticate | `{reason}` | `{ok:true}` 或 `{ok:false, code: cancelled\|failed\|locked\|not_available\|error, message}` |

详见 [biometric](biometric.md)。

## KRSecureModule（同步，返回 JSON 字符串）
| 方法 | 参数 | 返回 |
|---|---|---|
| get | `{key}` | `{ok:true, value}`；不存在或解不开 `{ok:false}` |
| put | `{key, value}` | `{ok}` |
| remove / clear | `{key}` / `{}` | `{ok}` |

详见 [secure](secure.md)。

## KRPushModule
| 方法 | 参数 | 回调 |
|---|---|---|
| register（异步单次） | `{}` | `{ok:true, provider, token}` 或 `{ok:false, code: not_configured\|failed, message}` |
| show | `{id, title, body, channel: vehicle\|service\|marketing\|progress, link?, progress?: 0..100}`；带 `progress` 时静默更新、不能划走，30 分钟没更新自动消失（iOS 只显示文字，不自动消失） | 无 |
| cancel / cancelAll / setBadge | `{id}` / `{}` / `{count}` | 无 |

通知点击由宿主直接交给页面栈的 `openLink(link, "push")`，不回到这个 Module。Kuikly 自带 `KRNotifyModule`，所以这里不叫那个名字。详见 [notify](notify.md)。

## KRScanModule（异步单次）
| 方法 | 参数 | 回调 |
|---|---|---|
| scan | `{}` | `{ok:true, text}` 或 `{ok:false, code: cancelled\|unavailable\|error, message}` |

相机权限由共享层先申请。详见 [scan](scan.md)。

## KRSocketModule（异步多次）
| 方法 | 参数 | 回调 |
|---|---|---|
| open | `{id, url, headers}` | 多次 `{event:"progress", type:"open"}`、`{event:"progress", type:"text", text}`；终态 `{event:"complete", code, reason}` 或 `{event:"error", message}` |
| send / close | `{id, text}` / `{id}` | 无 |

连接按 id 存在进程级的表里：`send` / `close` 可能来自另一条通道的 Module 实例。详见 [socket](socket.md)。

## KRDatabaseModule（异步单次）
| 方法 | 参数 | 回调 |
|---|---|---|
| query | `{db, sql, args:[]}` | `{ok:true, rows:[{列名: 值}]}` |
| batch | `{db, statements:[{sql, args}]}` | `{ok:true}`，失败整体回滚 |

失败 `{ok:false, code:"sql", message}`；`db` 只能用字母、数字、下划线、横线；同一个库按到达顺序串行执行。详见 [database](database.md)。

## KRStorageModule（异步单次）
| 方法 | 参数 | 回调 |
|---|---|---|
| usage | `{dirs:[绝对路径]}` | `{ok:true, image, web, dirs:[和参数一一对应], app, free, total}`，单位字节；`app` 是 App 的全部数据（不含安装包），`free` / `total` 是手机空间 |
| clean | `{dirs:[], olderThanMs, image: bool, web: bool}` | `{ok:true}`：清空目录里的内容、保留目录；`olderThanMs` 大于 0 时只删这么久没改过的 |

失败 `{ok:false, code:"io", message}`。遍历目录必须在后台线程。详见 [storage](storage.md)。

## KRAudioModule（异步单次）
| 方法 | 参数 | 回调 |
|---|---|---|
| recordStart | `{path}`：要写的 `.m4a` 文件，目录不存在时原生创建 | `{ok:true}`（已开始） |
| recordStatus | `{}` | `{ok:true, ms, db}`：已录时长、上次查询以来的最大音量（分贝，0 最大）；被打断返回 `interrupted` |
| recordStop | `{}` | `{ok:true, ms, size}`；太短返回 `too_short` |
| recordCancel | `{}` | 停止并删掉文件，不回调 |
| playStart | `{source}`：本地路径或 http(s) 地址 | `{ok:true}`（已出声）；先停掉正在播的 |
| playStatus | `{}` | `{ok:true, state: playing\|paused\|ended, ms, durationMs}`；没在播返回 `idle` |
| playPause / playResume / playSeek / playStop | `{}`，seek 是 `{ms}` | 不回调 |

录音和播放是进程级的，各只有一路，不属于某个 Module 实例。详见 [audio](audio.md)。

## KRShareModule（异步单次）
| 方法 | 参数 | 回调 |
|---|---|---|
| channels | `{}` | `{ok:true, channels:[渠道 id]}`：接了 SDK 并且装了对应 App 的，一定有 `system` |
| share | `{channel, type: link, url, title, description, image}`（`image` 是缩略图地址，可以为空）或 `{channel, type: image, image, title}`（`image` 是本地路径） | `{ok:true}`；`{ok:false, code: unsupported\|cancelled\|failed, message}` |

渠道 id 见共享层 `ShareChannel`。`im`、`copy_link`、`save_image` 在共享层处理，不会传到原生。详见 [share](share.md)。

## KRDeviceKeyModule（异步单次）
| 方法 | 参数 | 回调 |
|---|---|---|
| create | `{alias}` | `{ok:true, publicKey}`：X.509 SubjectPublicKeyInfo 的 Base64；同名的会被替换 |
| sign | `{alias, data, reason}` | 弹出指纹 / 面容验证后 `{ok:true, signature}`：SHA256withECDSA，DER 的 Base64 |
| remove | `{alias}` | 不回调 |

失败 `{ok:false, code: cancelled\|failed\|locked\|not_available\|key_lost\|error, message}`；`key_lost` 表示密钥不存在或因指纹变化作废。私钥必须在系统安全硬件里，每次签名都要验证。详见 [verify](verify.md)。

## KRWidgetModule（只发不收）
| 方法 | 参数 |
|---|---|
| update | `{id, title, value, unit, progress, progressText, status, footer, hint, link}`：保存内容并刷新桌面上的小组件；没添加时只保存 |

`id` 是小组件名（现在只有 `vehicle`）；`progress` 是 0–100，-1 不显示；`title` 为空时只居中显示 `hint`；`link` 是点击打开的链接。文字已按当前语言拼好，原生不做判断。见 [widget](widget.md)。

## 崩溃文件
原生侧把崩溃写成 `filesDir/crash/<毫秒>-<随机>.json`，共享层启动时导入并删除：
`{source: android|ios|ohos|kuikly, kind: FATAL|NON_FATAL|ANR, type, message, stack, time(毫秒)}`。
进程没有退出的异常（Kuikly 页面），写完再调 `AppHost.call("crash.import")` 立即导入。`filesDir` 必须与 `KRFileModule.filesDir` 相同。脱敏、合并、上报都在共享层，原生只管写。

## 宿主 → 共享层：配置
- 宿主打开每个 Kuikly 页面时注入 pageData：`apiBaseUrl`、`useMockApi`、`debug`、`deviceModel`、`versionCode`、`brand`、`channel`、`isDarkMode`、`language`（系统语言，BCP-47）、`fontScale`（系统字号倍率）、`llmBaseUrl`、`llmApiKey`、`llmModel`。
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
