# 扫码 `core.scan`

## 职责
打开全屏扫码页，识别二维码 / 条码，并判断内容类型。

## 入口
`core.scanner.scan(): AppResult<ScanContent>`（自动申请相机权限；用户取消返回 `AppError.Cancelled`）；页面里直接用 `rememberScanner(graph)`，它包含完整的后续处理。

| `ScanContent` | `rememberScanner` 的处理 |
|---|---|
| `Link` | 本 App 链接走路由（来源 `scan`，只能打开对外开放的页面）；网页先显示网址，确认后用系统浏览器打开 |
| `Vin` | 打开绑车页并填好车架号 |
| `Text` | 显示内容，可复制 |

码是任何人都能印的，内容一律按不可信输入处理：不要在 App 内网页打开陌生链接，也不要用扫到的内容直接执行操作。

## 原生实现
| 端 | 实现 |
|---|---|
| Android | `ScanActivity`（zxing-android-embedded，离线可用） |
| iOS | `AVCaptureMetadataOutput` |
| 鸿蒙 | Scan Kit 系统扫码页 |

## 测试
`FakeCodeScanner(result)`。远程开关 `Flags.SCAN` 可隐藏「我的」页入口。
