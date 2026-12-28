# 事件总线 `core.event`

## 职责
进程内的跨页面通知：发帖成功刷新社区列表、车辆切换后刷新爱车页、下单后刷新订单。全局状态（登录态、环境、主题）仍用 `StateFlow`，事件只用于「发生了一件事」。

## 入口
`core.events: EventBus`（`CoreGraph` 里一份，Kuikly 页面与原生页面共用）

## 对外接口
| 方法 | 说明 |
|---|---|
| `post(event: Any): Boolean` | 非挂起，缓冲 64 条，满了返回 false |
| `events<T>(): Flow<T>` | 按类型过滤订阅 |
| `all: SharedFlow<Any>` | 全部事件 |

## 用法示例
```kotlin
// 只在本模块用：定义在自己的包里；别的模块也要订阅：定义在 domain/contract
data class PostPublished(val id: String)

// 发帖页
graph.core.events.post(PostPublished(id))

// 社区页：页面销毁时 LaunchedEffect 自动取消订阅
LaunchedEffect(Unit) { graph.core.events.events<PostPublished>().collect { paginator.refresh() } }
```

## 注意
- 要不要用事件、跨模块怎么选，见 [模块之间怎么交互](../guide/module-interaction.md)。
- 请求成功后发的事件，请求要放在 `session.sameLogin { .. }` 里，否则换了账号之后，新账号的页面会收到旧账号的结果，见 [network](network.md#操作途中换了账号)。
- 没有粘性：订阅之前发出的事件收不到。需要「最新值」用 `StateFlow`。
- 事件用 data class / object，不要用字符串常量。
