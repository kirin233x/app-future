# 环境管理 `core.env` + `domain.env`

## 职责
管理后端环境（现网 / 镜像 / 预发布），调试包可运行时切换并持久化，切换后接口地址**立即生效**。

## 入口
`graph.env`（`EnvironmentManager`），环境列表在 `shared-domain/.../env/AppEnvironments.kt`。

## 对外接口

### AppEnvironment
| 字段 | 说明 |
|---|---|
| `id` | `EnvIds.PROD` / `EnvIds.MIRROR` / `EnvIds.PRE`，可自定义 |
| `name` | 展示名 |
| `apiBaseUrl` / `h5BaseUrl` / `trackerUrl` | 各类地址 |
| `extras` / `extra(key)` | 其他按环境区分的配置（如 appKey） |

### EnvironmentManager
| 成员 | 说明 |
|---|---|
| `current: StateFlow<AppEnvironment>` | 当前环境，UI 用 `collectAsState()` |
| `environments` / `find(id)` | 列表 / 查找 |
| `isProd` | 是否现网 |
| `switchable` | 是否允许切换（= `AppConfig.debug`；正式包为 false，且忽略已保存的选择） |
| `switchTo(id): Boolean` | 切换并持久化（`KvIds.SETTINGS` 的 `current_env`），通知监听者 |
| `reset()` | 恢复默认环境 |
| `addListener { old, new -> }` | 切换回调 |

### AppGraph 已做的接入
- `apiClient` 使用 `HttpConfig(baseUrlProvider = { env.current.value.apiBaseUrl })`：每次请求取当前环境地址。
- 切换环境 → `sessionManager.logout(ENV_CHANGED)`（不同环境 token 不通用）+ 埋点公共参数 `env` 更新。
- 宿主传入的 `apiBaseUrl`（Android `local.properties` 的 `app.apiBaseUrl` 等）覆盖「现网」地址。

## 用法示例
```kotlin
val env by graph.env.current.collectAsState()
Text("当前环境：${env.name}")
if (graph.env.switchable) graph.env.switchTo(EnvIds.PRE)

// 按环境取 H5 地址
val url = graph.env.current.value.h5BaseUrl + "/help"
```
切换界面：「我的 → 调试面板」（`ui/debug/DebugPage.kt`）。

## 新增环境
在 `AppEnvironments.all()` 里加一项（id 自定义即可），调试面板自动出现。

## 测试
`AppGraphTest.envSwitchChangesBaseUrlAndLogsOut` / `releaseBuildCannotSwitchEnv`。
