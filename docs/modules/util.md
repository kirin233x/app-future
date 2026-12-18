# 工具 `core.util` `core.time` `core.result` `uikit.util`

## 节流 / 防抖
| API | 位置 | 说明 |
|---|---|---|
| `Modifier.throttleClick(intervalMs = 600, enabled) { }` | uikit | 防连点（`AppButton` / `ListItem` 已内置） |
| `rememberDebouncer(waitMs = 300)` → `debounce { ... }` | uikit | 停止输入 waitMs 后执行，随组合自动取消 |
| `rememberThrottler(intervalMs = 500)` → `throttle { ... }` | uikit | 非点击场景节流 |
| `Debouncer(scope, waitMs).submit { } / cancel()` | core | 非 Compose 场景 |
| `Throttler(intervalMs) { nowMillis }.tryAcquire()` | core | |

```kotlin
val debounce = rememberDebouncer(300)
AppTextField(q, { q = it; debounce { suggestions = repo.search(it) } }, "搜索")
Box(Modifier.throttleClick(1000) { sendCommand() })
```

## 结果类型 `core.result`
| API | 说明 |
|---|---|
| `AppResult<T>` = `Success(value)` / `Failure(error)` | 所有可能失败的操作都返回它，不抛异常 |
| `onSuccess / onFailure / map / flatMap / getOrNull / getOrElse / errorOrNull` | |
| `appCatching { }` | 把异常包成 `AppResult` |
| `AppError` | `Network` / `Http` / `Business` / `Unauthorized` / `Parse` / `Validation` / `PermissionDenied` / `Platform` / `Cancelled` / `Unknown` |
| `error.userMessage` | 给用户看的中文提示 |

## 时间 `core.time`
| API | 说明 |
|---|---|
| `AppClock`（`graph.clock`） | 注入时钟，不要直接 `Clock.System.now()`；单测用 `FixedClock` |
| `DateTimes.format(instant, "yyyy-MM-dd HH:mm:ss")` / `formatMillis` / `parse` / `parseIso` | 格式化 / 解析（鸿蒙也可用） |
| `DateTimes.relative(instant, now)` | 刚刚 / 5 分钟前 / 昨天 12:00 |
| `DateTimes.formatDuration(ms)` | 01:02:03 |
| `today / startOfDay / isSameDay / daysBetween / weekdayName` | |

## 字符串 / 数字 / 校验 / 编码
| API | 说明 |
|---|---|
| `maskPhone()` / `maskMiddle()` / `ellipsize(n)` / `orIfBlank()` / `isDigitsOnly()` | 字符串 |
| `Double.format(2)` / `withThousands()` / `Long.toReadableSize()` / `toChineseShort()` | 数字（不要用 `String.format`） |
| `Validators.isMobile / isEmail / isSmsCode` | 校验 |
| `Ids.uuid()` / `Ids.short()` | ID |
| `Codec.base64Encode / base64Decode / base64UrlEncode / hex` | 编码 |

## 跨端注意
- 不用 JVM 专有 API（`String.format`、`java.*`、`System.currentTimeMillis`）。
- 正则在 Android 上是 ICU 引擎：字符类里的 `-` `]` `}` 要转义。
