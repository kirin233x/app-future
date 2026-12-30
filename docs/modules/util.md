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

## 桌面快捷方式 `core.system`
| API | 说明 |
|---|---|
| `setShortcuts(List<AppShortcut>)` | 长按 App 图标的菜单，启动时设置，内容在 `ui/router/DesktopShortcuts.kt`。鸿蒙只能写死在 `shortcuts_config.json`，两处一起改 |
| `canPinShortcut()` / `pinShortcut(AppShortcut)` | 放到桌面上，由系统弹窗确认；只有部分 Android 桌面支持，不支持时不显示入口 |

快捷方式按外部链接处理：只能打开 `exported = true` 的页面。要执行操作的（如用车场景）打开页面后必须先让用户确认，因为别的 App 也能打开同样的链接。

## 设备与安装包信息 `core.device`
| 字段 | 说明 |
|---|---|
| `platform` / `osVersion` / `deviceModel` / `brand` | 平台、系统版本、机型、品牌 |
| `appVersion` / `versionCode` | 版本号、构建号 |
| `channel` | 安装包渠道。Android 打包时传 `-Papp.channel=xiaomi`，默认 `official`；iOS 固定 `appstore`，鸿蒙固定 `appgallery` |
| `deviceId` | 安装级标识：App 自己生成的随机串，卸载重装后会变，不含硬件信息 |
| `userAgent` | `CarAI/0.1.0 (Android 14; Xiaomi 14; build 1; xiaomi)` |

业务接口（`graph.apiClient`）自动带 `User-Agent`、`X-App-Build`、`X-Channel`；`X-Device-Id` 等用户同意隐私协议后才带。隐私协议里要写明收集安装标识。

## 结果类型 `core.result`
| API | 说明 |
|---|---|
| `AppResult<T>` = `Success(value)` / `Failure(error)` | 所有可能失败的操作都返回它，不抛异常 |
| `onSuccess / onFailure / map / flatMap / getOrNull / getOrElse / errorOrNull` | |
| `appCatching { }` | 把异常包成 `AppResult` |
| `AppError` | `Network` / `Http` / `Business` / `Unauthorized` / `Parse` / `Validation` / `PermissionDenied` / `Platform` / `Cancelled` / `Unknown` |
| `error.userMessage` | 给用户看的提示。服务端或系统返回的内部错误（异常类名、SQL、网页、JSON）会换成通用文案，原文只进日志 |

### 失败了怎么处理
默认动作都有现成的，页面只写有特殊说法的情况：

| 情况 | 默认表现 | 页面怎么写 |
|---|---|---|
| 首次加载失败 | 整页错误，可以重试 | `StateView(resource.loadState, onRetry = resource::reload)`、`PagingList` |
| 首次加载时登录已失效 | 整页错误，按钮是「去登录」，登录后自动重新加载 | 同上，不用写代码。别的「重新加载没用」的错误在 `AppPage.recoveryOf` 加 |
| 有内容时刷新失败 | 内容保留，提示一句 | 同上，不用写；数据不是 `Resource` / `Paginator` 的自己调 `showError` |
| 点按钮、提交失败 | 提示原因；用户自己取消的不提示；正在显示同一句时不再弹 | `.onFailure { overlay.showError(it) }` |
| 权限被永久拒绝 | 弹窗引导去系统设置 | 同上；要说清用来做什么时像 `Scanner.kt` 那样自己写 |
| 登录失效 | 网络层只处理一次：换新令牌，换不了才登出。同时失败的请求都得到 `Unauthorized`，只提示一次 | 不用写 |

页面有更好的说法时在 `onFailure` 里自己处理，不要先调 `showError` 再补一句。

## 时间 `core.time`
| API | 说明 |
|---|---|
| `AppClock`（`graph.clock`） | 注入时钟，不要直接 `Clock.System.now()`；单测用 `FixedClock` |
| `ServerClock`（`core.serverClock`） | 服务器时间，由业务接口的响应头 `Date` 自动校准；活动倒计时、签名用它，用户改手机时间也不影响 |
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

## 展示格式化 `Formats`
| 方法 | 示例 |
|---|---|
| `count(n, zero = "0")` | `12345 → "1.2万"`，点赞 / 评论数；`zero = "赞"` 时 0 显示文字 |
| `price(cents, symbol = "¥", keepZeroCents = false)` | `129900 → "¥1299"`，`9990 → "¥99.9"`；金额统一用「分」 |
| `distance(meters)` | `850 → "850m"`，`12345 → "12.3km"` |
| `percent(ratio, decimals)` | `0.72 → "72%"` |
| `temperature(celsius)` | `24.5 → "24.5°C"` |
| `mileage(km)` | `12345.6 → "12,346km"` |

UI 组件 `PriceText`（大整数小分角、划线价、积分）基于 `Formats.price`。

## 轮询 `poll`
```kotlin
// 控车：下发指令后轮询结果
val r: AppResult<CommandResult> = poll(intervalMs = 2_000, timeoutMs = 30_000) { attempt ->
    when (val s = repo.commandStatus(id)) {
        is AppResult.Failure -> PollStep.Fail(s.error)
        is AppResult.Success -> if (s.value.done) PollStep.Done(s.value) else PollStep.Continue
    }
}
```
`PollStep.Done(value) / Fail(error) / Continue`；超时返回 `AppError.Platform("timeout", timeoutMessage)`；协程取消立即停止（页面关闭自动停）。

## 前后台 `core.lifecycle`
`foreground: StateFlow<Boolean>`；`onReturn { awayMs -> }` 回到前台时回调，按离开时长决定要不要刷新，返回取消函数。轮询和长连接在后台要停。单个页面的可见性用 `rememberPageVisible()`。

## 内存压力 `core.memory`
系统提醒内存紧张时，让出能重新加载的东西，避免 App 被系统结束。看 `core.memory.level`：

| 级别 | 什么时候 | 现在让出什么 |
|---|---|---|
| `LOW` | 有点紧 | 装饰性循环动画（`NativeLoop`）停下 |
| `CRITICAL` | 快要被系统结束 | 再加上：没选中的 Tab、被盖住的页面里的图片（`AppImage`），占位和滚动位置保留 |

| 端 | 来源 | 能给出的级别 |
|---|---|---|
| Android | `onTrimMemory` / `onLowMemory` | 两级都有；Android 14 起 App 在前台时系统不再提醒，只在退到后台后提醒 |
| iOS | `didReceiveMemoryWarning` | 只有 `CRITICAL` |
| 鸿蒙 | `EntryAbility.onMemoryLevel` | 两级都有；系统的 `MODERATE` 还不紧张，忽略 |

- 系统不通知「缓解」，30 秒没有新的提醒就恢复成 `NORMAL`。重复提醒只延长时间，不会重复处理。
- 恢复后不要马上全部重新加载：图片等到再次看见时才加载。新的使用方照这个做。
- 图片库自己的内存缓存由 Glide、SDWebImage 响应系统提醒清理，共享层不管。

## 屏幕控制 `uikit.util`
写在页面里，页面被盖住、切后台或关闭时自动还原；多处同时使用时最后加入的生效。

| Composable | 用途 |
|---|---|
| `KeepScreenOn(enabled)` | 屏幕常亮：视频、充电大屏 |
| `LightStatusBar(enabled)` | 页面顶部是深色图片时，状态栏用浅色文字 |
| `OnPicture(dark) { … }` | 盖在图片上的文字和按钮，颜色看图片深浅，不跟随 App 的深浅色 |
| `KeepAlive(active) { … }` | 几块内容轮流显示，切走时保留状态 |
| `KeepAlivePages(current, pages, { it.key }) { … }` | 同上，页面会增减时用：看过的留着，默认最多 3 个，再多的放掉最久没看的 |
| `KeepFresh(everyMillis) { … }` | 看得见时定时静默更新，看不见就停。里面调 `freshen`，见 [cache](cache.md) |
| `SecureScreen(enabled)` | 禁止截屏：数字钥匙、证件（iOS 只能遮住任务列表画面） |
| `ScreenBrightness(value, enabled)` | 出示二维码时调亮 |
| `LockOrientation(orientation, enabled)` | 视频横屏；大屏上系统可能忽略 |
| `rememberPageVisible()` | 页面是否可见：暂停播放、停止定时刷新 |

## 跨端注意
- 不用 JVM 专有 API（`String.format`、`java.*`、`System.currentTimeMillis`）。
- 正则在 Android 上是 ICU 引擎：字符类里的 `-` `]` `}` 要转义。
