# 本地开发交接

给第一次在自己电脑上接手这个工程的人。按顺序看完本页就能编译、运行、改代码。

## 1. 看文档的顺序
| 想知道 | 看 |
|---|---|
| 怎么装环境、跑起来 | [README](../README.md) →「快速开始」，再看本页第 2、3 节 |
| 分层、调用链、生命周期、线程 | [ARCHITECTURE](ARCHITECTURE.md) |
| 模块依赖、三方库、怎么升级 | [DEPENDENCIES](DEPENDENCIES.md) |
| 测试怎么分层、测了什么、真机要测什么 | [TESTING](TESTING.md) |
| 有哪些现成的能力 | [能力速查](CAPABILITIES.md) |
| 某个能力怎么用 | [modules/](modules/README.md) |
| 加业务 / 加原生能力 / 写原生页面 | [guide/](guide/)：`add-business-feature`、`add-native-capability`、`native-page` |
| 页面状态放哪、什么时候用 ViewModel | [viewmodel](guide/viewmodel.md) |
| 一个业务要用另一个业务的数据或界面 | [模块交互规范](guide/module-interaction.md) |
| UI 规范 | [组件规范](guide/component-guidelines.md)、[动效](guide/motion.md)、[大屏适配](guide/adaptive-layout.md) |
| **做完了什么、还差什么** | [功能清单](../specs/feature-list.md) |
| 底座建设期的计划和审查记录（历史，不是规则） | [milestones/](milestones/README.md) |
| 产品规划与缺口的背景 | [car-app-plan](product/car-app-plan.md)、[foundation-gap](product/foundation-gap.md) |
| **把老原生工程的业务迁过来**、本地开发每一步做什么 | [migration](guide/migration.md) |
| 怎么带着 AI 开发：任务怎么切、需求模板、怎么验收、改坏了怎么办 | [working-with-ai](guide/working-with-ai.md) |
| AI 按任务查步骤、错误写法对照 | [ai-cookbook](guide/ai-cookbook.md) |
| 开发约定（人和 AI 助手都遵守） | [AGENTS.md](../AGENTS.md)，所有工具都读这一份；`CLAUDE.md` 只有一行引用 |
| **什么不能改坏、由谁来拦** | [架构红线](RULES.md) |

读代码：`shared-core/CoreGraph.kt` → `shared-domain/AppGraph.kt`（公共设施 + 模块清单）→ 一个模块容器，例如 `mall/MallGraph.kt` → `shared-uikit/page/BasePage.kt` → `shared-ui-kuikly/main/MainPage.kt` → 任选一个业务页，例如 `mall/`。

## 2. 环境
| 用途 | 需要 |
|---|---|
| 单测 | JDK 17 或 21 |
| Android | 再加 Android SDK Platform 34，路径写进 `local.properties` 的 `sdk.dir` |
| iOS | macOS、Xcode、CocoaPods；重新生成工程需要 `gem install xcodeproj` |
| 鸿蒙 | DevEco Studio 6.0.2+（SDK API 22+）、`OHOS_SDK_HOME`；能访问 `mirrors.tencent.com` |
| 重新生成图标（可选） | Node.js |

**初始化**（每台电脑一次）：打开提交前的自动检查，下载与工程同版本的 Kuikly 源码给 AI 查 API，检查 JDK 和 SDK。
```bash
scripts/setup.sh
```
Windows 在 Git Bash 里运行；检查脚本需要命令行里有 `python3`。

本地要自己创建、不入库的文件（都有 `*.example` 模板，除 `sdk.dir` 外不填也能跑，默认用 Mock 接口）：
`local.properties`、`iosApp/iosApp/AppConfig.plist`、`ohosApp/entry/src/main/resources/rawfile/app_config.json`。

## 3. 日常流程
| 改了什么 | Android | iOS | 鸿蒙 |
|---|---|---|---|
| 共享层 Kotlin | 直接运行 | 直接在 Xcode 运行 | 先 `./ohosApp/build_shared.sh`，再在 DevEco 运行 |
| 本端原生代码 | 直接运行 | 直接运行；增删文件先跑 `gen_xcodeproj.rb` + `pod install` | 直接运行 |
| 三方库版本 | Gradle 同步 | `pod install` | ohpm 同步；共享层依赖再跑 `build_shared.sh` |

UI 改动先用 `scripts/preview.sh '页面名'` 看截图，不用等手机（[说明](guide/page-preview.md)）。提交前跑 `scripts/verify.sh`。

只在本地开发时，做完一个业务再跑 `scripts/verify.sh --full`：多 Android release 打包、界面基线、iOS 编译（Mac）、鸿蒙 `libshared.so`（设置了 `OHOS_SDK_HOME`）。推送到 GitHub 的 `master` 时，Actions（`.github/workflows/verify.yml`）会跑同样的检查，鸿蒙产物除外。

## 4. 常见问题
| 现象 | 处理 |
|---|---|
| 鸿蒙首次编译停在 `Downloading native dependencies` | 在下载约 500～900MB 的 LLVM，没有进度显示。看 `~/.konan/dependencies/cache/` 的文件是否在变大；太慢就从 `https://mirrors.tencent.com/nexus/repository/maven-tencent/kuikly-base/kotlin/native/` 手动下载同名文件，不解压放进该目录后重跑 |
| `OHOS SDK is not found` | `OHOS_SDK_HOME` 要指到 `sdk/default/openharmony` 这一层 |
| DevEco 提示缺少 `libshared.so` | 没跑 `build_shared.sh`，或 Windows 上没手动拷贝（见 README） |
| 鸿蒙报 `Bytecode HAR ... not supported when useNormalizedOHMUrl is not true` | `ohosApp/build-profile.json5` 的 product 里要有 `buildOption.strictMode.useNormalizedOHMUrl: true`（已配好）；DevEco 自动签名改写文件后确认它还在 |
| 鸿蒙 release 报 `garbage collector is thrashing` 或内存不足 | 用 `./ohosApp/build_shared.sh release` 打包，它给 8 GB；还不够就 `GRADLE_MEMORY=12g ./ohosApp/build_shared.sh release` |
| 鸿蒙改了 Kotlin 但没生效 | 要重跑 `build_shared.sh` |
| `pod install` 报找不到 shared framework | 先 `./gradlew :shared-umbrella:generateDummyFramework` |
| 链接报重复符号 / 找不到 `KRXxxModule` | iOS 增删文件后没重新生成工程 |
| 依赖下载失败 | Kuikly 只在腾讯镜像；公司网络要代理时写进 `~/.gradle/gradle.properties` 的 `systemProp.https.proxyHost / proxyPort` |
| Android 能编译但运行时 `PatternSyntaxException` | 正则在 Android 上要转义 `}` 和 `]`，桌面单测发现不了 |
| 页面显示「页面出错了」 | 页面上就有堆栈；日志过滤：Android `KRException`、iOS `[CarAI]`、鸿蒙 `CarAI` |
| 助手听错或没听懂、卡片显示不对、网页调不通方法、消息没弹通知 | 「我的 → 调试面板」（调试包）里的助手联调 / 卡片联调 / 网页联调 / 通知联调，会直接说明原因 |
| 鸿蒙编译提示 `ksp-2.0.21-1.0.27 is too old` | 正常提示，忽略 |

## 5. 工程现状
**已验证**：共享层单测、Android 打包与宿主测试、鸿蒙 Kotlin 编译、Android 渲染的页面截图、iOS 编译（GitHub Actions）。

**没有验证过的**：最近几批改动（折叠屏、动效、图标、后来新增的原生 Module、桌面快捷方式、充电进度通知、网络的证书配置 / 断点续传 / 流式响应、录音、选视频、分享、存储清理、设备密钥、桌面小组件、鸿蒙的文字对齐修正）的鸿蒙 ArkTS 编译与打包、三端真机。第一次在本地编译鸿蒙时可能要修少量编译错误，按 [TESTING](TESTING.md) 的真机清单过一遍。

**占位、接入前要换掉的**
| 内容 | 位置 |
|---|---|
| 接口 / H5 / 上报地址（`example.com`） | `shared-domain/.../env/AppEnvironments.kt` |
| App 链接域名 `app.example.com` | `Pages.kt` 的 `LINK_HOST`、`AndroidManifest.xml`、鸿蒙 `module.json5`、iOS Associated Domains（[router](modules/router.md)） |
| 分享链接的网页 | 帖子 `/post/:id`、商品 `/product/:id` 的分享地址用上面的链接域名，网页端要有对应页面给没装 App 的人看 |
| 协议正文 | `shared-domain/.../agreement/Agreements` |
| 注销账号 | 后端提供 `POST /user/deletion`（[business](modules/business.md)）；注销后果的说明（`me_delete_account_*`）要法务和运营确认 |
| 后端接口 | 全部是 Mock，路径与字段是自拟的，清单见 [business](modules/business.md) |
| 网页域名规则 | `shared-domain/.../web/AppWeb.kt` 的 `WebSites`，也可用远程配置下发（[web](modules/web.md)） |
| 网页免登录 | 后端要提供 `POST /auth/web-ticket`（[web](modules/web.md)） |
| 敏感操作验证 | 后端按 [verify](modules/verify.md) 提供接口并核对签名；目前只有 Mock；已接入注销账号，其他业务接口还没有要求凭证 |
| 服务页运营楼层 | 后端按 [ops-card](guide/ops-card.md) 在 `/service/home` 下发 `floor`，并在 `/app/config` 打开实验 `service_floor`；现在是 Mock |
| 灰度实验 | 后端按 [config](modules/config.md) 的「实验」下发 `experiments`，曝光数据收 `experiment_exposure` |
| 开屏 / 首页弹窗 | 后端按 [promotion](modules/promotion.md) 提供 `/app/promotions`；现在是 Mock 的示例活动 |
| 桌面小组件 | iOS 两个 target 选同一个 Team 并开通 App Group；iOS、鸿蒙在 App 没运行时不更新，要等接推送，见 [widget](modules/widget.md) |
| 通知屏蔽 | 推送要由服务端按用户的通知设置过滤，App 只能过滤前台消息（[business](modules/business.md)） |
| 举报处理 | `POST /reports` 只负责提交；审核后台和 24 小时内处理的流程要由运营和后端提供（App Store 对用户内容的要求） |
| 助手接真实模型 | 换成获准的模型后按 [assistant-data](guide/assistant-data.md) 第 4 节盲测，没过之前可以关掉 `assistant_cloud_cards_enabled` |
| 解锁诊断和提醒 | 后端提供控车失败的标准原因码、用车记录和本机操作编号的对应关系、走近车和钥匙开锁的记录；没有时多数失败只能说「原因不能确定」（[assistant](modules/assistant.md)） |
| 相册权限 | Android、iOS 直接读相册；上架 Google Play 要填权限用途说明，见 [media](modules/media.md) |
| 隐私协议要写明 | 读取相册里的照片和视频、安装标识 `deviceId`（同意后随接口发送，不含硬件信息）、本机保存浏览记录（`domain/user/BrowsingHistory.kt`）、助手把原话和查询结果发给云端大模型（[assistant](modules/assistant.md)）、评价和帖子图片会上传；用云端助手时，最近一笔订单的状态和金额会发给大模型服务商（不含商品名、收件人、运单号） |
| 充电设置的行为说明 | `car/ChargeSettingsPage.kt` 里的说明文字是按常见做法写的，要和车端实际行为核对 |
| 英文版 | 业务页面都有英文。还缺协议正文（法务提供）、助手对话（只支持中文）、登录校验提示；帖子、商品、菜单等内容要后端按 `Accept-Language` 返回（[i18n](modules/i18n.md)） |
| 匿名评价 | 由服务端隐藏真实用户，App 收到什么就显示什么（[business](modules/business.md)） |
| 埋点 / 推送 SDK | 三端 `KRTrackerModule.adapter`、Android `KRPushModule.adapter`（[tracker](modules/tracker.md)、[notify](modules/notify.md)） |
| 正式发布 | 每端打包前跑 `python3 tools/release/check.py android`（或 `ios`、`ohos`），列出还没换掉的 Mock、占位地址、签名、iOS 明文网络例外等 |
| 开发工具箱入口 | 目前 release 包也显示（方便看组件和调试面板），上架前在 `ui/me/MePage.kt` 那一行加 `if (graph.config.debug)`；切换环境、覆盖远程开关仍只有调试包能用 |
| Android release 签名 | 目前用 debug 签名（`androidApp/build.gradle.kts`），上架前换掉；R8 未开启 |
| 版本号 | 三端各自维护且目前不一致：Android `build.gradle.kts` 0.1.0、iOS `Info.plist` 1.0、鸿蒙 `app.json5` 1.0.0。启用版本升级提示前先统一 |

**已知、还没修的**
| 现象 | 原因与改法 |
|---|---|
| 帖子已删除、商品已下架时也显示「重新加载」 | 先和后端约定「内容不存在」的错误码，再在 `ErrorView` 里换成不带重试的画面 |

**对照理想 / 蔚来 / 特斯拉 / 小鹏的功能**：做了哪些、哪些没做和原因，见 [competitor-gap](product/competitor-gap.md)。车辆相关接口目前都是 Mock，字段要和后端对齐。

**还没做的业务**：支付（要先选渠道，再接三端 SDK；入口在 `order/OrderDetailPage.kt`）、服务页的 ETC / 发票 / 数字钥匙。路线见 [car-app-plan](product/car-app-plan.md)。

## 6. 代码生成工具
| 生成什么 | 命令 | 何时跑 |
|---|---|---|
| 新业务 / 新页面的骨架 | `python3 tools/new/new.py --help` | 加业务、加页面 |
| `AppIcons.kt` | `cd tools/icons && npm i && npm run gen` | 改了 `icons.json` |
| `docs/modules/components.md` | `python3 tools/docs/gen_components.py` | 新增组件或改了组件说明 |
| 三端 App 图标与启动图 | `node tools/app-icon/generate.js`（需要 Playwright 和 Chromium） | 改图标 |
| `IntentModelData.kt`（助手的本地模型） | 见 [intent-model](../intent-model/README.md) | 改了意图语料 |
| `iosApp.xcodeproj` | `ruby iosApp/scripts/gen_xcodeproj.rb` | 增删 iOS 源文件；在 Xcode 里手改的工程设置会被覆盖，长期设置写进脚本 |
