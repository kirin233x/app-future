# 远程配置与升级 `core.config` `core.update`

## 远程配置
不发版就能关掉有问题的功能、调参数、灰度。入口 `graph.remoteConfig`，配置项登记在 `domain/config/Flags.kt`。

```kotlin
val SCAN = ConfigKey.bool("scan_enabled", true)     // 还有 int / string / json
if (graph.remoteConfig[Flags.SCAN]) { ... }
val on by remember { graph.remoteConfig.flow(Flags.SCAN) }.collectAsState(graph.remoteConfig[Flags.SCAN])
```
- 优先级：本地覆盖（调试面板，仅调试包）→ 服务端 → 默认值。默认值必须是「服务端完全不可用时也能正常工作」的值。
- 接口 `GET /app/config`，返回一个扁平对象。启动后（隐私协议同意后）拉一次，回到前台且超过 30 分钟再拉；结果持久化，下次启动立即可用。
- 格式不对的值按默认值处理。功能全量后删掉对应的开关。
- 新配置让 App 一打开就崩溃时，会自动退回上次启动成功时用的那份，再不行就全用默认值；有问题的那份 24 小时内不再采用，见 [startup](startup.md)「启动自愈」。

## 版本升级
配置项 `app_update`（按平台分别下发）：
```json
{"latest": "1.2.0", "minSupported": "1.0.0", "notes": "1. ...", "url": "应用商店页面"}
```
| 情况 | 表现 |
|---|---|
| 当前版本低于 `minSupported` | 主页弹窗，不能关闭 |
| 低于 `latest` | 主页弹窗，点「以后再说」后同一版本 3 天内不再提示；「设置 → 版本」可随时查看 |

`url` 为空时不提示。App 不自己下载安装包。逻辑在 `UpdateChecker`，界面在 `ui/main/UpdatePrompt.kt`。

## 测试
`PlatformExtTest`（配置优先级、版本比较、提示间隔）。
