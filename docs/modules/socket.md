# 长连接 `core.net.socket`

## 职责
自动维持的 WebSocket：车况实时推送、客服消息。负责退避重连、心跳、网络切换、前后台、换账号。

## 入口
业务连接 `graph.socket`，消息分发 `domain.realtime.RealtimeDispatcher`，由启动任务 `realtime` 启动（[startup](startup.md)）。远程开关 `Flags.REALTIME` 默认关，服务端就绪后打开；Mock 模式不连接。

## 对外接口
| 成员 | 说明 |
|---|---|
| `SocketClient(engine, session, lifecycle, network, config) { request }` | `session` 为 null 时不连，变化时重连；`request` 每次连接前取最新地址和令牌 |
| `start(scope): Job` | 用 `AppRuntime.scope`；取消即断开 |
| `state` | `IDLE / CONNECTING / CONNECTED / WAITING / REJECTED` |
| `messages: SharedFlow<String>` / `send(text): Boolean` | 没连上时 `send` 返回 false，不排队 |

`SocketConfig` 默认：30 秒无消息发一次心跳，10 秒无回应判定断开；进后台 30 秒后断开；1～60 秒退避重连；关闭码 4001 表示令牌无效，不再重连，直到登录态变化。

## 服务端约定
地址是当前环境的 `apiBaseUrl` 换成 `wss` 再加 `/realtime`，请求头带 `Authorization`。消息格式 `{"type":"vehicle_status","data":{}}`；收到 `{"type":"ping"}` 要回任意一条消息。

## 注意
断开期间的消息不会补发：`state` 回到 `CONNECTED` 时要主动拉一次最新数据（车况、未读数已处理）。推送只当作「有变化」，内容以接口为准：`RealtimeDispatcher` 把连续的几次合并成一次刷新，同一条消息重复推送只算一次。控车结果不能只靠长连接，仍以轮询为准。

## 原生实现与测试
OkHttp WebSocket / `NSURLSessionWebSocketTask` / NetworkKit webSocket，连接存在进程级的表里。单测用 `FakeSocketEngine`。
