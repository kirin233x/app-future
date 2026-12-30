# 模块接口文档索引

每篇先写**职责**和**入口**，再写对外接口、用法、原生实现、测试；没有的部分就省略。只想查入口看[能力速查](../CAPABILITIES.md)。

| 模块 | 包 / 位置 | 文档 |
|---|---|---|
| 网络（GET / POST / 上传 / 断点续传 / 流式 / 证书） | `core.net` + `core.bridge` | [network.md](network.md) |
| 存储（MMKV / 文件 / 占用统计与清理） | `core.storage` | [storage.md](storage.md) |
| 日志 | `core.log` | [log.md](log.md) |
| 脱敏 | `core.mask` | [mask.md](mask.md) |
| 环境管理（现网 / 镜像 / 预发布） | `core.env` + `domain.env` | [env.md](env.md) |
| 打点上报 | `core.tracker` | [tracker.md](tracker.md) |
| 路由 | `core.router` + `uikit.router` | [router.md](router.md) |
| 业务（协议 / 车辆 / 社区 / 商城 / 服务） | `domain.*` | [business.md](business.md) |
| 购车：在售车型、整车订单、外部链接 | [car-sale](car-sale.md) |
| 助手（功能登记、本地意图模型、大模型、动态卡片） | `domain.assistant` + `ui.assistant` | [assistant.md](assistant.md) |
| 网页能力（JS 方法、域名规则、拦截器） | `core.web` + `domain.web` + `WebContainer` | [web.md](web.md) |
| **登录态、续期、换账号** | `domain.session` `domain.auth` | [session.md](session.md) |
| 权限 | `core.permission` | [permission.md](permission.md) |
| 定位 | `core.location` | [location.md](location.md) |
| 加解密 / 摘要 | `core.crypto` | [crypto.md](crypto.md) |
| JSON / 容错序列化 | `core.json` | [json.md](json.md) |
| 主题（深浅色 / 主题包 / 字号） | `core.theme` + `uikit.theme` | [theme.md](theme.md) |
| 工具（节流防抖 / 日期 / 格式化 / 校验 / 结果类型） | `core.util` `core.time` `core.result` `uikit.util` | [util.md](util.md) |
| Markdown（解析与显示） | `core.markdown` + `uikit.components.MarkdownText` | [markdown.md](markdown.md) |
| 通用组件（TabBar / 日期 / 城市 / Toast / Dialog …） | `uikit.components` | [components.md](components.md) |
| 分页（下拉刷新 / 加载更多） | `core.paging` + `uikit.components.PagingList` | [paging.md](paging.md) |
| 缓存与离线（缓存策略 / 离线写队列 / 网络状态） | `core.cache` `core.offline` `core.net.NetworkMonitor` | [cache.md](cache.md) |
| 崩溃监控 | `core.crash` | [crash.md](crash.md) |
| 国际化 | `core.i18n` + `uikit.i18n` | [i18n.md](i18n.md) |
| 事件总线（跨页面通知） | `core.event` | [event.md](event.md) |
| 图片和视频选择（相册 / 拍摄 / 压缩） | `core.media` | [media.md](media.md) |
| 敏感操作验证（指纹签名 / 短信）、设备密钥 | `domain.verify` + `core.deviceKeys` | [verify.md](verify.md) |
| 开屏广告、首页弹窗 | `domain.promotion` | [promotion.md](promotion.md) |
| 新功能引导、红点 | `core.badge`、`uikit.components.AppGuide` | [guide.md](guide.md) |
| 桌面小组件 | `core.widget`（`core.homeWidgets`） | [widget.md](widget.md) |
| 分享面板、分享渠道、海报 | `core.share` + `uikit.components.share` | [share.md](share.md) |
| 录音与播放 | `core.audio` | [audio.md](audio.md) |
| 生物识别（指纹 / 面容） | `core.biometric` | [biometric.md](biometric.md) |
| 安全存储（令牌、密钥） | `core.secure` | [secure.md](secure.md) |
| 通知与推送 | `core.notify` + `domain.push` | [notify.md](notify.md) |
| 扫码 | `core.scan` | [scan.md](scan.md) |
| 长连接 | `core.net.socket` + `domain.realtime` | [socket.md](socket.md) |
| 数据库 | `core.db` | [database.md](database.md) |
| 远程配置 / 功能开关 / 版本升级 | `core.config` `core.update` + `domain.config` | [config.md](config.md) |
| 启动任务编排（阶段、依赖、后台拉起只初始化需要的） | `core.startup` + `domain/AppStartup.kt` | [startup.md](startup.md) |
| 性能监控 | `core.perf` | [perf.md](perf.md) |
| 全链路追踪 | `core.trace`（`core.tracer`） | [trace.md](trace.md) |
| 原生桥接协议（全部 Module、两条通道） | `core.bridge` + `uikit.bridge` + 三端 `KR*Module` | [bridge.md](bridge.md) |
| 原生视图（视频 / 内嵌网页 / Lottie） | `uikit.components.media` + 三端宿主 | [native-view.md](native-view.md) |
| 草稿、最近使用、位置恢复 | `core.recent` | [storage.md](storage.md) |
| 前后台、内存压力 | `core.lifecycle` | [util.md](util.md) |
| 表单校验 | `core.form` + `uikit.components.input` | [components.md](components.md)「输入与控件」 |
| 二维码、条形码 | `core.qrcode` + `uikit.components.graphics` | [components.md](components.md)「媒体与图形」 |
| 城市数据 | `core.region` + `uikit.components.picker` | [components.md](components.md) 末尾 |
| 弹窗排队 | `core.overlay` + `uikit.components.overlay` | [components.md](components.md)「浮层怎么用」 |
| 窗口、折叠屏 | `core.window` + `uikit.window` | [adaptive-layout.md](../guide/adaptive-layout.md) |
| 平台能力的总接口 | `core.platform` | [ARCHITECTURE.md](../ARCHITECTURE.md) 第 2 节 |
| 3D 模型（车模展示、涂装、标签） | `core.scene3d` + `uikit.components.media` + 三端宿主 | [scene3d.md](scene3d.md) |
| 原生页面接口（原生页面调共享逻辑） | `core.bridge.NativeApi` + `domain.host` + `AppHost` | [native-api.md](native-api.md) |

包名前缀：`core` = `com.carai.app.core`，`uikit` = `com.carai.app.uikit`，`domain` = `com.carai.app.domain`。
