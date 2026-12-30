# 扫码 `core.scan`

## 选择入口

- 页面用 `rememberScanner(graph)` 打开全屏扫码页并处理结果。远程开关 `Flags.SCAN` 控制「我的」页入口。
- 只取结果用 `core.scanner.scan(): AppResult<ScanContent>`。它会申请相机权限、识别二维码或条码，用户取消时返回 `AppError.Cancelled`。绑车页和 H5 的 `device.scan` 都走这条路径，不会自动跳转。
- 页面和助手拿到 `ScanContent.Link` 后都调用 `openUrl(content.raw, LinkSource.SCAN)`。业务 scheme 在这里统一分发，两个入口共用同一份注册表。

## 业务注册 scheme

以精选的商品码 `carai-product://p1` 为例。在业务自己的 `XxxGraph` 初始化时注册一次，现有模块由 `AppGraph` 在启动时组装。无需在扫码组件、助手或三端系统配置中添加分支。

```kotlin
// MallGraph.kt
private val PRODUCT_ID = Regex("""[A-Za-z0-9_\-]{1,64}""")

// 放在 MallGraph 类内
init {
    core.router.scanSchemes.register("carai-product") { id ->
        if (PRODUCT_ID.matches(id)) "product/$id" else null
    }
}
```

扫码后，处理器收到 `p1`，返回 `product/p1`。[路由](router.md)按已登记的 `/product/:id` 打开商品详情，参数为 `id=p1`、`_source=scan`。商品码里夹带路径或查询参数（如 `carai-product://p1?redirect=login`）会被拒绝。

### 注册与分发约定

- 注册名不带 `://`，以英文字母开头，后续允许英文字母、数字、`+`、`-`、`.`。整段匹配，忽略大小写。重复、格式错误、占用 App 自有 scheme、`http`、`https` 或 `file`、`javascript` 等保留协议时，注册立即报错。
- 处理器收到 `://` 后的原文，保留大小写、路径、查询串和片段，不做 URL 解码。扫码链接最长 2048 个字符。业务校验内容后返回应用内相对路径，动态参数用 `Url.encode` 编码。无法识别时返回 `null`，不要返回完整 URL 或转发给另一个 scheme。
- 处理器只做同步解析。不要打印码的内容、直接跳页、发请求或执行支付、控车等操作。需要确认的操作交给目标页面。
- 只有 `LinkSource.SCAN` 会触发注册表。系统拉起、推送、H5 和普通应用内链接仍用原规则。目标页须在 `AppRoutes` 中标记 `exported = true`，仍会过滤保留参数，执行协议、登录等前置检查。冷启动时只解析一次，主页就绪后继续路由。

## 默认处理

| `ScanContent` | `rememberScanner` 的处理 |
|---|---|
| `Link` | 注册的业务码、App 链接和已配置域名的 HTTPS 链接先走路由。普通网页用 [`WebScenes.SCAN`](web.md) 在应用内打开，陌生网站先确认，不提供登录态和车辆信息。其他未知协议提示不支持 |
| `Vin` | 打开绑车页并填好车架号 |
| `Text` | 显示内容，可复制 |

## 原生实现

| 端 | 实现 |
|---|---|
| Android | `ScanActivity`（zxing-android-embedded，离线可用） |
| iOS | `AVCaptureMetadataOutput` |
| 鸿蒙 | Scan Kit 系统扫码页 |

## 测试

用 `FakeCodeScanner("carai-product://p1")` 模拟相机，`RecordingNavigator` 检查页面和参数。运行 `./gradlew :shared-domain:jvmTest --tests '*ScanSchemesTest'`。

真机可用 [`QrCode`](components.md) 展示 `carai-product://p1`，分别从「我的」和助手扫码，检查都能打开同一件商品。再从绑车页扫码，确认不会跳到商品详情。
