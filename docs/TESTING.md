# 测试设计

## 1. 分层
逻辑尽量放在 core / domain，用 JVM 单测覆盖；宿主只测「真实系统行为」；界面用截图自查；剩下的靠真机清单。

| 层 | 测什么 | 位置 | 运行环境 |
|---|---|---|---|
| 铁律检查 | 分层、是否绕过底座、三端登记是否齐全、组件有没有演示、Repository 有没有单测、测试数量、版本一致、密钥、正则转义、文档链接、文档里提到的 `graph.xxx` / `core.xxx` / 源文件是否还在、文案有没有写死在页面里 | `tools/check/rules.py` | Python，约 3 秒 |
| 检查自己的测试 | 故意写错几十处，确认每一处都会被发现 | `tools/check/test_rules.py` | Python，约半分钟 |
| 钩子和迁移脚本的测试 | 改文件后的检查在 worktree 里也有效；老工程扫描、规格核对 | `tools/hooks/test_hooks.py`、`tools/migrate/test_legacy.py` | Python，约 10 秒 |
| 能力单测 | 门面逻辑、状态机、**原生协议的收发格式** | `shared-core/src/commonTest` | JVM，几秒 |
| 业务单测 | 登录态、前置条件、Repository、离线、GenUI | `shared-domain/src/commonTest` | JVM，几秒 |
| Android 宿主测试 | 页面栈、进程恢复、Deep Link、数据库真实 SQL | `androidApp/src/test` | Robolectric，约 1 分钟 |
| 页面截图 | 真实 Kuikly 页面的样子与点击流程 | `scripts/preview.sh` | Robolectric，约 30 秒 |
| 界面基线 | 代表页面有没有意外的变化 | `scripts/baseline.sh` | Robolectric，约 40 秒 |
| 真机 | 原生 Module、渲染差异、手感 | 第 5 节清单 | 三端真机 |

iOS、鸿蒙宿主目前没有自动化测试：两端的协议格式由共享层单测约束，实现靠真机清单。

## 2. 命令
提交前一条命令跑完铁律检查、单测、Android 打包、鸿蒙 Kotlin 编译：
```bash
scripts/verify.sh
```
也可以单独跑：
```bash
python3 tools/check/rules.py
```
```bash
./gradlew :shared-core:jvmTest :shared-domain:jvmTest
```
```bash
./gradlew :androidApp:assembleDebug
```
```bash
./gradlew -c settings.ohos.gradle.kts :shared-umbrella:compileKotlinOhosArm64
```
改了 Android 宿主、路由或页面栈，再跑：
```bash
./gradlew :androidApp:testDebugUnitTest
```
只跑一个测试类：加 `--tests '*AuthTest'`。报告在各模块的 `build/reports/tests/`。`PagePreviewTest` 不传页面时显示为跳过，是正常的。第一次跑 Robolectric 会从 Maven 下载 Android 运行时。

### 界面基线
12 张截图（社区、爱车、登录 × 浅色、深色、特大字号、890×626）存在 `androidApp/src/test/baselines/`，改了颜色、字号、底座组件后比一比：
```bash
scripts/baseline.sh
```
有差别就失败，对比图从左到右是旧、新、差别。**由人看过图**，是想要的变化才更新，一次写明更新哪几张：
```bash
scripts/baseline.sh accept car-dark car-light
```
AI 不能自己更新基线：把对比图给负责人看，得到同意再执行。基线是在 Linux 上截的，换电脑后没改代码就报差别时，看过图再更新成本机的。推送到 GitHub 时会再比一次，对比图在那次运行的 `baseline-diff` 里。只有 Android 的画面；iOS、鸿蒙要真机截图，还没有。

### 完整检查
只在本地开发时，做完一个业务、收工前跑一次。比平时多 Android release 打包、宿主测试、界面基线、iOS 编译（Mac）、鸿蒙 `libshared.so`（设置了 `OHOS_SDK_HOME`），做不了的会列出来：
```bash
scripts/verify.sh --full
```
真机验证让 Claude 用 skill `device-verify`。

### 推送到 GitHub 以后
GitHub Actions 会再跑一遍，并多做两件事：Android release 打包、iOS 模拟器编译（不签名）。每次运行的 Summary 里有版本、大小、和基线的差别。iOS 显示 cancelled 且没有步骤，是 GitHub 没有空闲的 macOS 机器，不是代码问题，在 Actions 页面点 Run workflow 再跑一次。等不及时，共享代码能不能过 iOS 编译可以在 Linux 上先查：`./gradlew -Pkuikly.ios=true -Pkotlin.native.enableKlibsCrossCompilation=true :shared-umbrella:compileKotlinIosArm64`；不包括 `iosApp` 的原生代码和最后的链接。**没有**检查的：鸿蒙 HAP 打包、三端真机，见第 5 节。

### 正式发布前
检查这台电脑上的配置（Mock、占位地址、签名、开发入口、版本号），有一项不对就失败：
```bash
python3 tools/release/check.py android
```
换成 `ios`、`ohos` 检查另外两端。平时打的包过不了是正常的。

### 造故障
都只在测试源集里，正式包没有：
| 要模拟 | 用什么 |
|---|---|
| 旧响应晚到、服务器没有响应、超时、错误码、取消 | `support/FaultyBackend`（domain 测试）：`holdResponse` / `holdRequest` / `fail` / `reply` |
| 原生不回调、回调两次、取消后才回调 | `FakeNativeChannel`：不登记处理函数就是不回调；把 `emit` 存下来想什么时候调就什么时候调 |
| 时间流逝、过期 | `FixedClock.advanceMillis` |
| 整机断网 | `core.network.update(NetworkType.NONE)`；手动调试用调试面板的模拟断网（只在调试包） |

## 3. 现有覆盖
按范围列出主要的，不是全部；每个测试类开头写了它测什么。

| 测试类 | 覆盖 |
|---|---|
| `FaultyBackendTest` | 测试设施自检：乱序、超时、错误响应、没有响应、取消都能稳定造出来 |
| `ModuleContractTest` | 模块对外接口（`domain/contract`）和模块自己的数据一致；商品是否适配当前车 |
| `PostDetailViewModelTest` | ViewModel 单测样板：加载、重试、每个操作、别处的变化同步过来、关闭 |
| `GarageViewModelTest` `BookingViewModelTest` `FeedbackViewModelTest` | 车库与邀请；选车不影响当前车、换城市清空门店、防重复提交；草稿自动保存与恢复、提交后不再存回 |
| `HttpCacheTest` | 带请求头才存、请求不返回缓存、主动读、按用户和语言隔离、不该存的不存；对象 / JSON / 文本 / 原始响应 |
| `DownloadAndStreamTest` `ServerClockTest` | 断线续传、杀进程后续传、内容变了重下、没有进展放弃；SSE 跨包解析、错误内容不当成事件；时间校准后重签重发一次 |
| `HostRulesTest` `ApiHostsTest` | 域名匹配（含伪造域名）、签名、重试重新签名、证书配置传到原生、gzip 默认值 |
| `KRHttpModuleTest` `HttpTlsTest`（androidApp） | 真实连接：gzip 解压、上传、下载、续传、流式；自签名证书、公钥固定、额外证书不对其他域名生效；跳过校验只影响打开它的请求 |
| `HttpLogTest` | 请求 key、逐行脱敏、关闭脱敏只影响控制台、正式包强制脱敏、字段规则表 |
| `NetTest` `SerializationTest` | URL、请求头、错误归一化、重试；服务端字段类型不符、缺失、坏元素 |
| `OfflineTest` | 缓存淘汰、用户隔离、请求合并、离线队列顺序与重启恢复 |
| `RouterStackTest` `RouterRequirementTest` `DeepLinksTest` | 页面栈、返回结果、连点、登录后回跳、恶意链接 |
| `ChannelTest` `FoundationTest` `PlatformExtTest` | 全部原生协议；分页、轮询、媒体；安全存储、推送、扫码、长连接重连与心跳、数据库升级、远程配置、版本比较 |
| `CapabilityTest` `CrashTest` | 摘要、脱敏、环境、权限、坐标；崩溃脱敏合并、授权前不上传 |
| `FormTest` `I18nThemeTest` `KvTimeUtilTest` `MediaUtilTest` `DisplayMathTest` `WindowInfoTest` `LifecycleTest` | 表单校验、语言与字号、时间、二维码、断点与折痕、前后台 |
| `AuthTest` `SessionSecurityTest` | 登录、401、并发和迟到的 401 只换一次令牌、网络失败不登出、令牌只发给业务域名、旧数据迁移、密钥库写入 / 删除失败后令牌不落盘、不恢复旧登录 |
| `SessionSwitchTest` `AccountSwitchTest` | 请求或指令进行中换了登录：不借用新令牌、不改新登录的数据；同车同指令只发一次、两辆车互不阻塞 |
| `AccountIsolationTest` | 请求进行中换了账号：点赞、收藏、评论、发帖的结果不通知新账号，断网的点赞不排进新账号的队列；购物车连点和结算在 `CartTest` |
| `DeleteAccountTest` | 注销只清自己的：等结果时换了账号、退出、重新登录；账号 id 和键重名、带符号；协议和选中的车；退出旧账号和登录新账号同时发生 |
| `TelemetryTest` | 同意、撤回、再次同意隐私协议后的埋点、崩溃上报、设备标识；重复初始化不重复登记 |
| `AppGraphTest` `CarAppTest` `InfraTest` `NativeApiTest` | 环境切换、协议、车辆、点赞同步、离线、原生页面接口 |
| `ControlApprovalTest` | 高风险控车、场景、安装车辆系统、授权用车：没有凭据不发出；确认期间换车、重新登录、改内容、过期、取消都不发出；助手同一套规则 |
| `WebBridgeTest` `WebTest` | 网页方法的权限、凭证、事件、限频；域名规则、登录票据 |
| `MessageTest` | 消息、免打扰、屏蔽、偏好同步；反馈、发帖 |
| `LatestFactsTest` `TrustedFactsTest` `BusinessFactsTest` | 可信事实：几份数据只认最新的；回答过程中过期、换车、换账号；没查过不能说成事实，一般知识不受影响；控车结果和订单由客户端写；新业务不用改核心 |
| `CloudDataTest` `AnswerFreshnessTest` `NumberCheckTest` `DiagnosisEvidenceTest` | 助手说的是不是真的：发给云端的只有登记过的字段、过期的数据不能用、数字和状态对得上、控车结果按编号指认并检查权限 |
| `AssistantSessionTest` `IntentModelTest` | 确认与身份验证、参数清洗、云端兜底；本地模型与训练端一致、准确率下限 |
| `DslParserTest` `ActionAndAgentTest` | GenUI 解析容错、车控风险分级 |
| `PageStackTest` `KRDatabaseModuleTest` | Android 页面栈与进程恢复；SQL 类型与事务回滚 |
| `CommandLifecycleTest` `CommandOperationTest` `CommandChannelTest` `OperabilityTest` `UnlockNoticeTest` | 控车指令：受理、成功、失败、结果未知；没弄清楚之前不重发；近场和云端切换；连续解锁失败的提醒 |
| `DataSyncTest` `StateRaceTest` `OrderedStateTest` `StatusFreshnessTest` | 旧响应晚到、重复推送、两条线程同时改，都不能退回旧数据 |
| `VehicleAccessTest` `VehicleAbilityTest` `VehicleShareTest` | 车主、家庭成员、授权用户能做什么；不同车型的功能差异 |
| `LaunchGuardTest` `CircuitBreakerTest` `MemoryPressureTest` `UploadQueueTest` `PageRestoreTest` | 连续启动失败自愈、熔断、内存紧张、上传续传、被系统回收后恢复 |
| `ProtocolModuleTest`（androidApp）`ProtocolStreamTest` | 用协议文件里的样例调用真实的 Android Module；原生不按协议来时明确失败 |
| `AssistantFallbackTest` `DiagnosticIntentTest` `AssistantHistoryTest` | 助手关掉某一项后权限和确认不放松；问原因的一轮只能查询；换号换车时清理 |
| `VisualBaselineTest` `PaletteTest` `AccessibilityTest`（androidApp） | 界面基线、对比度、读屏内容 |
| `FileLogTest` `StorageManagerTest` | 日志攒批写入、按大小和天数轮转、导出时不再增长；占用分类、只清选中的 |
| `StartupTest` `AppStartupTest` | 阶段顺序、依赖、失败只影响后继、等隐私同意；蓝牙 / 推送 / 小组件拉起时各自只执行需要的任务 |
| `AudioVideoTest` `ShareTest` `NativeProtocolTest` | 录音到时限、中断丢弃文件、播放切换；只列可用渠道、没接 SDK 返回不支持；设备密钥和小组件协议 |
| `VerifyTest` `PromotionTest` `VehicleWidgetTest` `DeviceIdentityTest` | 指纹签名与短信、密钥失效后关闭、按账号开通；开屏只用下载好的图、弹窗次数上限；小组件跟随车况；安装标识在同意隐私协议后才发送 |
| `HomeWidgetsTest`（androidApp） | 小组件没数据时显示提示、有数据时显示共享层给的内容 |
| `WebFileChooserTest`（androidApp） | 网页选文件：类型过滤、取消后能再点、不收本 App 的私有文件 |
| `AssistantStreamTest`（androidApp） | 假模型经真实网络层显示在助手页：长文、混排、历史、纯文字回退；划走后不拉回、写完不重建；打印性能数据 |
| `CarSaleTest`、`CarHomeTest`（androidApp） | 购车：先看哪个、横划卡的顺序；绑了五辆车也看得到购车；在车、订单、购车之间切换不重复请求，看得见时才静默更新，滑海报换车；选配算价、心愿单按账号分开、分享海报不带隐私信息；车型、订单、车辆链接打开对应画面，写错时有说明 |
| `CarControlsTest`（androidApp） | 爱车页控车：两排、左滑翻页，空调开关和调温面板，安全模式的控车面板，图标跟随主题包 |
| `UnlockNoticeCardTest`（androidApp） | 断网时点两次解锁，爱车页出现提醒，点「已解决」收起 |
| `PagePreviewTest.keyboardDoesNotCoverTheField`（androidApp） | 键盘弹起后输入框露在键盘上方，收起后页面恢复 |
| `KRLottieViewTest`（androidApp） | Lottie 动画循环、暂停、只播一次的回调、停在指定进度、文件不存在或损坏时报错 |
| `KRAppWebViewTest`（androidApp） | 键盘弹起时网页只让出被挡住的部分 |
| `AlbumReaderTest`、`MediaPickerPageTest`（androidApp） | 读相册的分页、筛选、压缩、超大视频，不能读别的应用的内容；选满后不能再选，没有权限时引导去设置，回来自动刷新 |
| `HostResultsTest`（androidApp） | 选图时，图片读完之前代理页不关（关了读取授权会被收回） |

## 4. 怎么写新测试
**业务 / 能力**：不碰全局的 `App` / `Kit`，全部用替身组装。
```kotlin
@Test fun likeFailureRollsBack() = runTest {
    val graph = AppGraph(CoreGraph.forTest(), AppConfig(useMockApi = true))
    ...
}
```
| 需要 | 用 |
|---|---|
| 接口返回 | `MockHttpEngine`，或 `api/mock/` 里的 Mock 接口 |
| 时间 | `FixedClock`、`runTest` 的虚拟时间；不要 `delay` 真实等待 |
| 存储 | `InMemoryKeyValueStore`、`InMemorySecureStore`、`InMemoryFileSystem` |
| 原生能力 | 各能力的 `Fake*`；测协议格式用 `FakeNativeChannel` |

| 改动 | 至少要有 |
|---|---|
| 新接口 / Repository | 成功、业务错误、断网各一条 |
| 全局状态 | 登出或换账号后清空；旧请求晚到不覆盖 |
| 新原生能力 | 协议测试（方法名、参数、成功 / 取消 / 失败）+ 真机清单加一行 |
| 新 ViewModel | 加载失败后重试、每个操作、提交失败后内容还在、别处的变化同步过来 |
| 新路由 | 前置条件；`exported` 页面对缺失和非法参数的处理 |
| 修 bug | 先写能复现的测试 |
| UI | 浅色、深色、`SIZE=890x626` 各截一次图；长文案看 `UI_LANG=en FONT=xlarge` |

**桌面单测发现不了的**：正则在 Android 上更严格；Kotlin/Native（iOS、鸿蒙）的线程与内存行为；Kuikly 在三端的渲染差异；Module 在原生页面里（没有 Kuikly 页面时）的行为。

## 5. 真机清单
发版前三端各过一遍。能力入口：我的 → 开发工具箱。

| 项目 | 步骤 → 预期 |
|---|---|
| 启动 | 首次启动 → 隐私协议 → 主页；四个 Tab 快速连点不卡不崩；圆钮打开助手，头像打开「我的」 |
| 登录 | 验证码 `123456` 登录 → 杀进程重开仍是登录态；卸载重装 → 未登录（iOS 重点看） |
| 下拉刷新 | 购车页分别按在标签、海报、参数、按钮上往下拉，都能刷新；内容一次弹回，不上下抖；上方不露黑边。用力甩到顶不会误刷新。订单列表、社区关注、我的订单也各试一次，三端都要看 |
| 换车动画、排序 | 绑两辆以上：先把第一辆转到别的角度，再切到第二辆，前一辆开走、第二辆以默认角度开进来，不闪、不卡，下面换成第二辆的车况；连着快速切也不乱。我的车库点「排序」拖动，横划卡顺序跟着变，重启后还在 |
| 爱车页切换、购车 | 点名称展开横划卡，点订单、再点回自己的车，在「爱车 / 购车」之间来回点：切换不卡，切回来 3D 车不重新加载；购车和订单里状态栏变成浅色文字；左右滑海报跟手，往下滚出现权益和亮点；选配换颜色时车跟着变；分享订单能存图、二维码能扫开；订单里的车一半是线稿一半是颜色。没登录时打开就是海报 |
| 购车链接 | 从浏览器或备忘录点 `carai://car_model?id=X7`、`carai://car_model?category=SUV`、`carai://car_order?id=CO20261201`：App 开着、没开着都各试一次，直接到对应画面，返回到主页；没登录点订单 → 先登录再到订单 |
| 控车 | 未登录点控车 → 依次引导登录、同意协议、绑车 → 回到爱车页再点一次能下发；解锁要先确认再按指纹，取消不下发；助手出了「解锁车辆」确认卡片后去切换车辆，再点确认 → 提示已作废 |
| 车辆升级、授权 | 系统升级：下载 → 立即安装 / 预约安装 / 打开夜间自动升级，都先确认再按指纹，取消后状态不变；关闭自动升级不用验证。授权给别人：手机号不对时先提示、不弹指纹；确认框里的手机号、权限、期限和填的一致 |
| 返回 | 系统返回手势 / 返回键 → 逐级返回，动画方向正确；鸿蒙侧滑 |
| 网络 | 演示页 GET / 上传 / 下载有进度；飞行模式打开社区 → 显示缓存和离线提示 |
| 扫码 | 扫 `carai://home?tab=service` → 到服务页；扫 17 位车架号 → 绑车页已填好；拒绝相机权限 → 引导去设置 |
| 通知 | 发一条 → 点击回到爱车页；App 被杀掉后点击也能打开 |
| 通知设置 | 用调试面板 → 通知联调模拟收到各类消息：关掉一类消息 → 不再弹出；免打扰时段内只进消息中心；关闭内容显示 → 横幅不露内容 |
| 鸿蒙文字对齐 | 组件目录「字号」的「对齐」：文字都在底色里面；服务页宫格的图标和文字上下对齐；列表右侧说明不出屏；短、长两种 Toast 居中；直板、宽屏、折叠展开各看一次 |
| 键盘 | 意见反馈点「联系方式」、维保预约点「备注」、绑车页、登录页、写评论弹窗：输入框都在键盘上方，底部按钮贴着键盘，收起后恢复；三端都看，iOS 和鸿蒙注意键盘上方有没有多出一条空隙；横屏再看一次 |
| 网页 | 工具箱 → 网页容器：逐个点方法有返回；点 page.confirmLeave 后「模拟返回」会先问；切深色时网页收到事件；普通网站标题下显示域名；带 `<input type=file>` 的网页能选文件、取消后还能再点；点页面底部的输入框不会被键盘挡住；`alert` / `confirm` 会弹出；点文件下载会问是否用浏览器打开 |
| 助手 | 「开空调 26 度」直接执行；「解锁车辆」先确认再验证指纹；「打开通知设置」跳转；键盘弹起时输入栏在键盘上方；问「这周开了多少公里」能看到柱状图，点柱子显示数值 |
| 发帖 | 选图上传 → 发布 → 社区列表最前面出现；写一半退出 → 存草稿，再进来还在 |
| 选照片 | 换相册、看大图、播放视频、拍一张；只允许一部分照片时选择更多；iOS 选一张只在 iCloud 上的照片 |
| 图片 | 选图、拍照、长按大图保存 → 相册里有 |
| 录音 | 工具箱 → 系统与媒体：录音时声波随声音变化，播放、暂停、继续正常；录音时来电 → 提示中断；录到一半返回 → 麦克风标志消失 |
| 视频 | 选视频、拍视频 → 时长和尺寸正确、竖拍不横、能播放；选一个超过 200 MB 的 → 提示太大 |
| 分享 | 帖子和商品的分享按钮 → 面板只有能用的渠道；生成海报 → 图片和二维码都在，保存到相册、用「更多」发出去都正常；扫海报上的码能打开对应页面 |
| 屏幕 | 平台能力页逐个打开常亮、防截屏、亮度、横屏 → 返回后全部恢复 |
| 数据库 / 安全存储 | 插入、查询、重启后仍在 |
| 敏感操作验证 | 设置里打开「指纹 / 面容验证」→ 短信 `123456` → 开通；演示页「验证后授权用车」直接按指纹；系统里新录一个指纹后再试 → 提示重新开通并改用短信 |
| 开屏 / 弹窗 | 装好第一次打开：没有开屏，有活动弹窗；等 10 秒后杀掉再开：出现开屏，倒计时、跳过、点开都试一下；再开一次：不再出现 |
| 桌面小组件 | 长按桌面添加「车况」→ 显示提示或车况；App 里锁车 / 解锁后回桌面看有没有变；点一下打开爱车页；退出登录后变成「登录后查看车况」；切深色看颜色 |
| 生物识别 / 定位 | 成功、取消、拒绝权限各一次 |
| Lottie 动画 | 工具箱 → Lottie 动画：三端画面一致，暂停后接着播，只播一次的能重播，拖滑块画面跟着走，切后台再回来不重播已播完的 |
| 视频播放 | 播放自动横屏，切后台暂停，返回恢复竖屏 |
| 外观 | 切深色、主题色、最大字号、英文 → 无截断、无白块 |
| 折叠屏 | 展开、合上、半折 → 布局切换且页面状态不丢，折痕处没有内容 |
| 原生页面 | 工具箱 → 原生页面 → 与 Kuikly 页面共用登录态 |
| 性能 | release 包滑动社区列表；调试面板看启动与页面耗时 |
