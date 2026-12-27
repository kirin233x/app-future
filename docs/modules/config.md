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

## 实验 `graph.experiments`
比较两种样式、文案、排序哪个更好。实验登记在 `domain/config/AppExperiments.kt`，第一个方案是默认方案。

```kotlin
val COMMUNITY_LAYOUT = Experiment("community_layout", listOf("grid", "list"))
val layout by rememberExperiment(graph, AppExperiments.COMMUNITY_LAYOUT)
val shown = layout                                    // 这一次画出来的方案
if (shown.variant == "grid") { ... }
rememberExposure(feed, onSeen = { graph.experiments.exposed(shown) }) { ... }   // 用户真的看到了才报
```
**谁负责什么**：服务端决定做什么实验、放多少人、什么时候结束；客户端按约定的算法算出自己在哪一组，不存结果。服务端不下发每个人的分组：配置存在本地，换账号后会用错。

`/app/config` 里的 `experiments`：
```json
[{"id": "community_layout", "variants": {"grid": 50, "list": 50}, "layer": "feed", "from": 0, "to": 20,
  "platforms": ["android", "ios", "ohos"], "minVersion": "1.2.0", "maxVersion": "", "startMs": 0, "endMs": 0}]
```
| 字段 | 说明 |
|---|---|
| `variants` | 方案 → 百分比，加起来不超过 100 |
| `layer` + `from` / `to` | 占这一层的哪一段人。同一层的实验段不重叠就不会同时进两个；不写 `layer` 就是单独放量，加大 `to` 时原来的人不换组 |
| 其他 | 平台、版本、时间，不写就是不限；时间按服务器校准过的判断。开着的页面到了开始、结束时间会自己换，回到前台也重新算；不轮询，只等到下一个时间点（最长一小时核对一次） |

- **用默认方案、也不报曝光**的情况：没下发、写错、版本不符、没开始或已结束、不在放量范围、这个版本不认识的方案。一条写错只影响这一条。
- **关停**：从列表里删掉，客户端下次拉到配置就回到默认。**全量**：下发 `"exp.community_layout": "list"`，所有人用这个方案，不算实验数据；之后发版删掉实验代码。
- 登录后按账号分组，没登录按设备。重启不变，换账号重新算。同一账号同一方案一次启动只报一次 `experiment_exposure`（`id`、`variant`）。
- 界面用 `rememberExperiment` 拿到 `Assignment` 照着显示，看到后把**同一个** `Assignment` 传给 `exposed(..)`（`rememberExposure(onSeen = ..)`）：上报时再算一次可能已经过期或换了账号，会记错方案。
- 开始实验后不要改 `variants` 的比例和 `id`，会有人换组；要改就换一个新 `id`。
- **不能用实验关掉安全校验**：登录、授权、控车确认、协议都不接实验和开关。
- 调试面板可以指定方案。

分组算法（服务端用同样的算法核对，不能改）：
```python
def bucket(salt, unit):  # unit = 用户 id 或 deviceId，返回 0..99
    return int.from_bytes(hashlib.md5(f"{salt}:{unit}".encode()).digest()[:3], "big") % 100
# 在不在实验里：from <= bucket(layer or id, unit) < to
# 哪个方案：按方案名排序后累加百分比，第一个大于 bucket(id + "/variant", unit) 的
```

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
`ExperimentsTest`（分组、互斥、定向、写错的配置、曝光）；`PlatformExtTest`（配置优先级、版本比较、提示间隔）。
