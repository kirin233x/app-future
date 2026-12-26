# 日志 `core.log`

## 职责
统一日志出口：自动脱敏，三端分别输出到 Logcat / NSLog / hilog，最近 500 条留在内存（调试面板），INFO 以上写进文件（问题反馈时附带）。

## 对外接口
| API | 说明 |
|---|---|
| `Logger("Tag")` → `.v/.d/.i/.w/.e(msg, throwable?)` | 推荐：每个类一个 Logger |
| `log.d { "耗时计算的 $msg" }` | 惰性，级别不够时不拼字符串 |
| `Log.d/i/w/e(tag, msg)` | 静态写法 |
| `Log.minLevel` | 最低级别（默认 DEBUG） |
| `Log.maskSensitive` | 是否自动脱敏（默认 true：手机号、身份证、银行卡、邮箱） |
| `Log.sinks: List<LogSink>` | 输出通道；`CoreGraph` 初始化时设为「平台通道 + 内存 + 文件 + 崩溃轨迹」 |
| `graph.core.memoryLog.entries() / dump() / clear()` | 内存日志 |

### 日志文件 `graph.core.fileLog`
INFO 以上的日志写进 `filesDir/logs/`（`20261226-0.log`），`AppRuntime` 启动后自动开始，业务不用管。

| 方法 | 说明 |
|---|---|
| `flush()` | 立即写盘；平时攒 1 秒写一次，进程被杀最多丢最后 1 秒 |
| `export(maxBytes = 2MB): List<String>` | 取要上传的文件路径（旧的在前），之后的日志写进新文件，上传中的文件不会再变 |
| `clear()` / `dir` | 清空 / 目录 |

- 单个文件 512 KB，最多 6 个，只留 7 天，在 `FileLogOptions` 里改。
- 上传：`graph.uploadRepository.logs(fileLog.export())`，返回一个地址。**只能在用户主动同意后上传**，现在只有意见反馈页用（「附带运行日志」开关），传不上去不影响提交。
- 内容和 `Logger` 一样先脱敏，异常堆栈也脱敏。

自定义通道：实现 `LogSink`，加进 `Log.sinks`。日志会留存或离开手机的，`retained` 必须返回 true（永远只拿到脱敏后的内容）。

## 原生实现
`uikit/bridge/KuiklyPlatformServices.kt` 的 `RoutingLogSink`：Kuikly 线程上 → Kuikly `KLog` → 宿主 `KRLogAdapter`（Android `adapter/Adapters.kt`、iOS 默认 NSLog、鸿蒙 `AppKRLogAdapter.ets`）；其它线程（原生页面调共享逻辑时）→ `KRSystemModule.log`（Logcat / NSLog / hilog）。

## 注意
- 不要用 `println`。
- 不要打印 token / API Key；大模型请求的 `LoggingInterceptor` 已关闭 body 日志。
