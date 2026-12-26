# 崩溃监控 `core.crash`

## 职责
捕获未处理的异常和手动上报的问题，连同崩溃前的操作轨迹一起**先脱敏、再落盘**，用户同意隐私协议后上报；没同意之前只存在本地。

```
Kotlin 协程 ─ crash.handler ────────────────┐
手动 ─ crash.report ────────────────────────┤→ CrashReporter（脱敏 → 合并 → 落盘）→ CrashUploader（HTTP）
Kuikly 页面 / 原生崩溃 ─ filesDir/crash/*.json ┘                                   └→ CrashSink（Bugly / Sentry）
```

## 入口
`core.crash: CrashReporter`；页面里优先用 `rememberSafeScope()` / `SafeLaunchedEffect`。

## 对外接口
| 成员 | 说明 |
|---|---|
| `report(error, note = "")` | 上报已捕获的异常；`note` 说明当时在做什么，不要放用户输入 |
| `handler(where): CoroutineExceptionHandler` | 加到自建的长期作用域里，异常会记录而不是结束进程 |
| `breadcrumb(type, message)` | 手动加一条轨迹。页面、点击、请求（方法 + 路径 + 状态码，不含参数）、警告日志已自动记录；保留最近 40 条 |
| `setContext(key, value?)` | 附加信息（当前车型、实验分组）；版本、机型、系统、环境、语言、网络、页面已自动带 |
| `setUser(userId?)` | 只保存哈希。登录 / 登出时 `AppGraph` 已调用 |
| `records: StateFlow<List<CrashRecord>>` | 本地记录（最多 20 条，最新在前），`record.dump()` 是可复制的文本 |
| `uploader` / `uploadEnabled` / `flush()` | 上报通道 / 是否允许离开设备 / 立即上报 |
| `importNative(live)` | 导入原生写的文件；启动时自动调用 |

同一问题按「类型 + 堆栈前几帧」合并计数；每次运行最多记录 50 次非致命异常。监控自身的任何错误都会被吞掉，不影响业务。

### uikit
| API | 说明 |
|---|---|
| `rememberViewModel(keys) { scope -> }`（`uikit.util`） | 创建 ViewModel，离开页面或 key 变化时取消它的协程；异常同样会上报 |
| `rememberSafeScope(where)` | 代替 `rememberCoroutineScope()`：点击回调里的异常会上报，页面继续可用 |
| `SafeLaunchedEffect(key, where) { }` | 代替 `LaunchedEffect` |

直接用 `rememberCoroutineScope()` 时，一个没捕获的异常会让整个页面停止重组：Android 显示错误页，**iOS / 鸿蒙进程直接退出**。

## 用法示例
```kotlin
val scope = rememberSafeScope("order")
AppButton("提交") { scope.launch { graph.mall.orderRepository.submit(order) } }

runCatching { parse(raw) }.onFailure { core.crash.report(it, "解析首页配置") }
```

## 三端捕获范围
| | Android | iOS | 鸿蒙 |
|---|---|---|---|
| 原生未捕获异常 | ✅ 写文件后交还原来的 handler | ✅ `NSException`，写完交还之前的 handler | ✅ `errorManager`（注册后系统不再结束进程） |
| Kuikly 页面异常 | ✅ 进程继续，显示错误页 | ✅ 同步写文件，**进程必定退出**（Kotlin/Native 的行为） | ✅ 渲染层拦下的显示错误页；协程里没捕获的会终止进程，按原生崩溃记录 |
| 信号类崩溃（野指针、OOM） | Android 11+ 只知道发生过 | ❌ | ✅ 下次启动由 `hiAppEvent` 告知，带符号帧 |
| ANR / 卡死 | Android 11+ 系统退出记录，含主线程堆栈 | ❌ | ✅ `APP_FREEZE` |

- Android 不做主线程看门狗：要常驻线程，且「5 秒没响应」不等于系统判定的 ANR，误报多；代价是 Android 10 及以下没有 ANR 数据。
- iOS 不自己写信号处理器：很容易在处理器里二次崩溃，也会和崩溃 SDK 抢。需要完整数据时接 Bugly / PLCrashReporter。
- 堆栈没有做符号还原：Android 混淆后要用 mapping，iOS 要用 dSYM。

## 错误页
| | 调试包 | 正式包 |
|---|---|---|
| 首帧就失败，或页面协程已停止 | 错误页 + 可复制的堆栈 | 「页面出错了」+ 重试 / 返回 |
| 首帧之后渲染层拦下的异常 | 同上，可关闭继续用 | 只记录；同一页面第 3 次才显示 |

iOS 进程会退出，没有机会显示：调试包改为下次启动时弹出上次的崩溃堆栈（`KRCrashPage`），正式包无提示。
调试面板「崩溃记录」区块可以查看、复制、立即上报、清空。

## 接入崩溃 SDK
HTTP 上报接口 `POST /client/crashes`（body `{records:[CrashRecord]}`，2xx 即成功）是**占位**，后端约定后改 `HttpCrashUploader`。

接 Bugly / Sentry 时实现宿主的 `CrashAdapter`（iOS `KRCrashAdapter`）并赋值给 `KRTrackerModule.crashAdapter`：SDK 自己抓原生崩溃，共享层捕获的问题经它转交。只在用户同意隐私协议后调用。SDK 的初始化也要放在同意之后（`AppGraph.startTracking`）。

## 原生实现
| 端 | 捕获 | 错误页 |
|---|---|---|
| Android | `crash/CrashCatcher.kt`（`MainApplication` 第一行安装） | `crash/PageErrorGuard.kt`（要不要显示）+ `crash/ErrorPage.kt` |
| iOS | `Host/KRCrashCatcher.m`（`didFinishLaunching` 第一行安装） | `Host/KRCrashPage.m` |
| 鸿蒙 | `kuikly/CrashCatcher.ets`（`EntryAbility.onCreate` 第一行安装） | `kuikly/PageErrorGuard.ets` + `components/ErrorPage.ets` |

文件格式见 [bridge.md](bridge.md#崩溃文件)。

## 测试
`CrashTest`：脱敏、合并、限流、同意前不上报、轨迹归属（本次 / 上次运行）、损坏文件。单测用 `FakeCrashUploader`。

## 注意
- 不要用 `runCatching` 吞掉异常又不上报。
- `CancellationException` 不算异常，会自动忽略。
