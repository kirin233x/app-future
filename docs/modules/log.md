# 日志 `core.log`

## 职责
统一日志出口：自动脱敏，三端分别输出到 Logcat / NSLog / hilog，同时保留最近 500 条在内存（调试面板 / 问题反馈）。

## 对外接口
| API | 说明 |
|---|---|
| `Logger("Tag")` → `.v/.d/.i/.w/.e(msg, throwable?)` | 推荐：每个类一个 Logger |
| `log.d { "耗时计算的 $msg" }` | 惰性，级别不够时不拼字符串 |
| `Log.d/i/w/e(tag, msg)` | 静态写法 |
| `Log.minLevel` | 最低级别（默认 DEBUG） |
| `Log.maskSensitive` | 是否自动脱敏（默认 true：手机号、身份证、银行卡、邮箱） |
| `Log.sinks: List<LogSink>` | 输出通道；`CoreGraph` 初始化时设为「平台通道 + MemoryLogSink」 |
| `graph.core.memoryLog.entries() / dump() / clear()` | 内存日志 |

自定义通道（例如写文件 / 上报）：
```kotlin
class FileLogSink(private val files: FileSystem, private val path: String) : LogSink {
    override fun log(level: LogLevel, tag: String, message: String, throwable: Throwable?) {
        if (level >= LogLevel.WARN) files.writeText(path, "${level.label}/$tag: $message\n", append = true)
    }
}
Log.sinks = Log.sinks + FileLogSink(core.files, logPath)
```

## 原生实现
`uikit/bridge/KuiklyPlatformServices.kt` 的 `RoutingLogSink`：Kuikly 线程上 → Kuikly `KLog` → 宿主 `KRLogAdapter`（Android `adapter/Adapters.kt`、iOS 默认 NSLog、鸿蒙 `AppKRLogAdapter.ets`）；其它线程（原生页面调共享逻辑时）→ `KRSystemModule.log`（Logcat / NSLog / hilog）。

## 注意
- 不要用 `println`。
- 不要打印 token / API Key；大模型请求的 `LoggingInterceptor` 已关闭 body 日志。
