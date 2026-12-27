# 全链路追踪 `core.tracer`

## 职责
把一次操作（点开一个页面、绑一辆车）里发出的请求、重试和原生调用记在一起，出问题时能看到慢在哪、错在哪，并用同一个 id 对上服务端日志。

## 自动记录的
- **打开页面**：`Router` 真正打开一个 Kuikly 页面时开始，页面显示出首个有效内容时结束（[perf](perf.md)）；失败、没出内容就离开也会结束。原生页面不记。
- 页面打开期间，`rememberSafeScope`、`rememberViewModel`、`rememberResource`、分页列表里发出的请求。直接写在 `LaunchedEffect` 里的请求不会记到，需要时包一层 `withContext(LocalPageLoad.current!!.trace)`。
- 每次真正发出的请求记一步（重试各算一次），每次异步单次的原生调用（`NativeChannel.await`）记一步。多个地方同时发出的相同 GET 会合并，只记在第一个名下。

## 自己记一次操作
```kotlin
val trace = core.tracer.start("bind_vehicle")
scope.launch(trace) {
    span("ocr") { recognize() }          // 可选：把一段本地处理记成一步
    trace.end(if (ok) SpanStatus.OK else SpanStatus.ERROR)
}
```
`end` 只有第一次有效，之后发出的请求不再属于它。没人结束的最多留 20 个，超过就按取消结束。

## 数据去向
| 去向 | 内容 | 限制 |
|---|---|---|
| 内存 | 最近 50 次，每次最多 50 步 | 调试面板 → 操作追踪 |
| 日志 | 每次操作一行，INFO | 跟随日志文件的大小上限 |
| 自己的服务端 | 请求头 `traceparent`（W3C 格式，每次重试的 span 不同） | 同意隐私协议后；只发给业务接口的域名，图片站、大模型、第三方收不到 |
| 埋点 `perf_trace` | id、操作名、耗时、结果、各步 | 同意隐私协议后；按 `Flags.TRACE_PERCENT` 抽样，默认 5%，最多 4000 字符 |
| 意见反馈 | 最近 5 次操作的 id | 用户勾选附带设备信息时 |
| 崩溃上报 | 最后一次操作的 id | 随崩溃上报 |

接口名去掉了参数和 id。**`span` 的名字和 params 里不能放令牌、VIN、正文**。

## 关闭
远程配置 `trace_percent = 0`：不上报、也不带请求头，手机上仍保留最近 50 次。

## 测试
`TracerTest`（并发不串、重试、取消、未授权不外发、上限）、`OpenPostTraceTest`（打开帖子详情、反馈关联）、`PageLoadTest`。服务端按 `traceparent` 关联要后端接入后验证。
