# 底座能力盘点：离功能复杂的 App 还差什么

按「真实 App 会遇到的场景」盘点（2026-12）。结论分三类：已补进底座、需要外部账号 / SDK 时再接、暂不做。

## 1. 已经补上的
| 场景 | 以前的问题 | 现在 |
|---|---|---|
| 登录令牌过期 | 收到 401 直接登出，用户频繁重新登录 | 自动换新、并发只换一次、换不到才登出（[network](../modules/network.md)） |
| 令牌的存放 | 明文 KV | 系统密钥保护（[secure](../modules/secure.md)） |
| 通知与推送 | 没有 | 本地通知、分类、权限、令牌登记、点击跳转；厂商 SDK 有接入点（[notify](../modules/notify.md)） |
| 扫码 | 入口是占位 | 三端扫码；链接 / 车架号 / 文本分别处理（[scan](../modules/scan.md)） |
| 实时更新 | 只有轮询 | 长连接：重连、心跳、前后台、换账号（[socket](../modules/socket.md)） |
| 大量本地数据 | 只有 KV / 文件 | 数据库 + 升级脚本 + 事务（[database](../modules/database.md)） |
| 线上出问题要关功能 | 只能发版 | 远程配置与功能开关（[config](../modules/config.md)） |
| 版本升级 | 没有 | 可选升级、强制升级（[config](../modules/config.md)） |
| 不知道线上快不快 | 没有数据 | 冷启动、页面打开、慢请求（[perf](../modules/perf.md)） |
| 写到一半退出 | 内容丢失 | 草稿箱；搜索历史（[storage](../modules/storage.md)） |
| 视频 / 二维码 / 证件页 | 不能控制屏幕 | 常亮、防截屏、亮度、横屏，离开自动还原（[util](../modules/util.md)） |
| 用户反馈问题没有日志 | 只有控制台 | 脱敏后写文件并轮转，反馈时经同意附带（[log](../modules/log.md)） |
| 占用空间越来越大 | 看不到也清不掉 | 按类型统计和清理，含图片缓存（[storage](../modules/storage.md)） |
| 后台拉起时什么都初始化 | 启动代码写死 | 启动任务按阶段、依赖和拉起原因执行（[startup](../modules/startup.md)） |
| 录音、选视频 | 没有 | [audio](../modules/audio.md)、[media](../modules/media.md) |
| 分享到微信、微博等 | 只有系统面板 | 渠道面板、海报；SDK 有接入点，没接时返回不支持（[share](../modules/share.md)） |
| 敏感操作验证本人 | 只有本机指纹，服务端不知道 | 设备密钥签名，服务端核对，用不了改短信（[verify](../modules/verify.md)） |
| 开屏广告、活动弹窗 | 没有 | 后台下发，控制时间和次数（[promotion](../modules/promotion.md)） |
| 桌面小组件 | 没有 | 三端原生显示车况（[widget](../modules/widget.md)） |
| 保存图片 | 没有 | 大图长按保存到相册（[media](../modules/media.md)） |

## 2. 需要外部条件时再接
位置已经想好，等账号、协议或 SDK 确定后按这里做。

| 场景 | 等什么 | 接法 |
|---|---|---|
| 地图 SDK 嵌入（充电地图、车辆位置） | 高德 / 花瓣地图 Key | 原生 View，参考 [native-view](../modules/native-view.md)；复杂地图页用原生页面 |
| 蓝牙 / NFC / UWB 数字钥匙 | 车企协议与证书 | 新 Module + 原生后台服务；凭证放 `core.secure`。不要在共享层写蓝牙状态机：后台唤醒三端差异太大 |
| 分享渠道（微信、微博、抖音、小红书、IM） | 各开放平台账号 | 写一个 `ShareAdapter`，见 [share](../modules/share.md) |
| 支付 | 商户号 | 新能力 `pay`：SPI 只有 `pay(orderInfo)`，结果以服务端查询为准，不信任客户端回调 |
| 微信 / 华为账号 / Apple 登录 | 开放平台账号 | 新能力 `oauth`：原生只负责拿到授权码，换令牌走服务端 |
| 锁屏卡片（实时活动 / 实况窗） | 产品定义 | 各端原生开发；数据由 App 写入共享目录，不能直接用 Kuikly |
| 掉帧、卡死、内存监控 | APM 厂商 | 宿主初始化；放在 `Telemetry.enable` 之后（需隐私授权） |
| 在线客服、直播 | 供应商 | 优先用对方的 H5 / 原生 SDK 页面，经 `native/xxx` 路由打开 |

## 3. 上架前要做的工程工作
| 事项 | 说明 |
|---|---|
| 持续集成 | 已有：推送后自动跑铁律检查、单测、Android 打包、iOS 编译、鸿蒙 Kotlin 编译（`.github/workflows/verify.yml`）。还缺鸿蒙打包，要华为 SDK 和签名 |
| Android 混淆与瘦身 | R8 目前没开。开启后要保留 Kuikly、MMKV、序列化类，并整体回归一遍 |
| 证书固定 | 底座已支持，在 `domain/env/ApiHosts.kt` 登记（[network](../modules/network.md)）。控车接口建议开启，但要先有证书轮换方案，否则换证书会让旧版本全部断网 |
| 应用链接域名 | `app.example.com` 是占位，替换步骤见 [router](../modules/router.md) |
| 隐私合规 | 新增相机、相册、通知的用途说明要写进隐私协议；提升协议 `version` 会让用户重新确认 |

## 4. 暂不做
| 场景 | 原因 |
|---|---|
| 大文件断点上传 | 目前只上传图片，压缩后直接传已够；发长视频时再加（上传队列 `graph.uploads` 和下载的断点续传已支持） |
| 定时本地通知 | 保养、年检提醒由服务端推送更可靠，Android 还需要精确闹钟权限 |
| 后台定位 | 审核风险高，车辆位置来自车端，不需要手机后台定位 |
| 动态下发代码 | 商店政策风险；开关和 GenUI 已覆盖主要需求 |
