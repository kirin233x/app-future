# AI 开发手册：照着做

给 AI 助手看的操作步骤。规则在 [AGENTS.md](../../AGENTS.md) 第 0 节，这里是具体做法。路径里的 `...` 是 `src/commonMain/kotlin/com/carai/app`。

## 1. 按任务找步骤

### 新业务（列表 + 详情 + 接口）
```bash
python3 tools/new/new.py feature trip_record 行程记录
```
需要登录加 `--login`。会生成 Model、Repository、模块容器 `XxxGraph`、Mock 接口、单测、两个页面，并登记好路由和 `AppGraph`，直接能编译。然后：
1. `shared-domain/.../domain/triprecord/TripRecord.kt`：按接口文档改字段和路径。除 id 外都给默认值。
2. `shared-domain/.../domain/api/mock/TripRecordMock.kt`：改成接近真实的数据，要有超长文字和空字段。
3. `shared-domain/src/commonTest/.../TripRecordTest.kt`：每个业务分支一条用例。
4. 跑 `./gradlew :shared-domain:jvmTest`，**通过后再写界面**。
5. 两个页面里按设计稿改 `TODO(骨架)` 处。
6. 在入口页面加 `Router.push(Pages.TRIP_RECORD_LIST)`。
7. 截图，再跑 `scripts/verify.sh`，最后做[架构检查](../../.claude/skills/architecture-check/SKILL.md)。

### 迁移老原生工程的业务
用 skill `migrate-feature`：`native-scanner` 写规格 → 用户确认 → 接口和单测 → 页面 → 对照规格验收。老代码只用来弄清楚要做什么，不翻译它的写法。接真接口用 skill `connect-backend`。

### 新页面（数据用现成的）
```bash
python3 tools/new/new.py page trip_setting 行程设置 --dir trip
```
| 页面类型 | 照着哪个文件写 |
|---|---|
| 分页列表 | `shared-ui-kuikly/.../ui/demo/PagingDemoPage.kt` |
| 瀑布流 + 分类 Tab + 点赞 | `ui/community/CommunityTab.kt` |
| 详情 + 底部按钮 | `ui/mall/ProductDetailPage.kt` |
| 表单 + 选择器 + 提交 | `ui/service/BookingPage.kt` + `domain/service/BookingViewModel.kt` |
| 表单 + 传图 + 自动存草稿 | `ui/feedback/FeedbackPage.kt` + `domain/feedback/FeedbackViewModel.kt` |
| 离开页面、断网后还要继续传图 | `ui/community/PostEditorPage.kt`（`graph.uploads`） |
| 表单有没保存的内容时，返回前先确认 | `rememberLeaveGuard`（`ui/common/LeaveGuard.kt`），用法见 `ui/order/AddressesPage.kt` |
| 操作多、状态多（3 个以上提交，或 6 个以上状态） | `ui/community/PostDetailPage.kt` + `domain/community/PostDetailViewModel.kt`，规则见 [viewmodel.md](viewmodel.md) |
| 带校验的表单 + 登录回跳 | `ui/pages/LoginPage.kt` |
| 设置项列表 | `ui/me/SettingsPage.kt` |
| 定位 + 不分页的列表 | `ui/service/ChargingStationsPage.kt` |

### 给已有业务加接口
改 4 处，缺一不可：Repository 接口 → `RemoteXxxRepository` 实现 → `api/mock/XxxMock.kt` → 单测。参考 `domain/service/Service.kt`。有校验、有多个步骤时再加 UseCase（参考同文件的 `CreateBookingUseCase`），校验失败返回 `AppError.Validation("给用户看的话")`。

### 用别的业务模块的数据、能力或界面
**不能 import 对方的包，也不能 `graph.` 直接拿对方的 Repository / Manager**（检查会报「模块不能直接用」）。按 [module-interaction.md](module-interaction.md) 的表选：读数据或调能力 → `graph.xxxApi`；刚发生的事 → 事件；开页面 → 路由；嵌界面 → `ModuleViews`。照着写：`ui/mall/ProductDetailPage.kt`（精选读当前车）、`domain/vehicle/VehicleCarApi.kt`（爱车提供接口）。报错时改代码，不要改 `tools/check/modules.py` 的分组。

### 给网页（H5）加方法、加域名
方法写 `WebModule`，登记到本模块 `XxxGraph` 的 `webModules`；域名写 `WebSites`。打开网页的地方只传 `scene`，不传回调。步骤见 [web.md](../modules/web.md)；加了方法要同时更新 `docs/web-sdk/` 的两个文件和 `WebTest` 里的清单。

### 让助手支持一个新功能
写 `XxxSkill` 登记到本模块 `XxxGraph` 的 `skills`；会影响人身或财产的必须 `FunctionRisk.HIGH`。步骤见 [assistant.md](../modules/assistant.md)。

写完在「调试面板 → 助手联调」里输入几种说法，看是不是认到自己的功能、参数有没有丢。常见错误：把带参数的说法（「空调低两度」）写进 `examples`，参数会丢；要写进 `patterns` 或 `sayings`。

### 给助手的卡片加组件
先看现有组件够不够（`Metric`、`Table`、`Timeline`、`List`、`Gauge`、`Chart`、`ActionGroup`…，见 `domain/genui/registry/ComponentRegistry.kt`）。

**只有一个业务用得上的**（胎压图、车辆场景…）登记在业务模块，不改公共的组件表：
1. domain 里写 `ModuleCard(ComponentDef(..), example)`，放进本模块 `XxxGraph.cards`，参考 `vehicle/VehicleSkill.kt`。
2. ui 里按同一个名字写画法，加进 `runtime/ModuleAssembly.kt` 的 `ModuleViews.cards`，参考 `car/VehicleCardViews.kt`。
3. 会话和提示词不用改，大模型自动就能用；运营楼层不会跟着多出来。在「调试面板 → 卡片联调」看效果。

**大家都用得上的**加进公共的组件表：
1. `ComponentRegistry.default()` 登记名称、说明、属性。数值和数据源用 `REF_ONLY`，不让大模型自己写数字。
2. `ui/genui/render/GenUiRenderer.kt` 的 `RenderNode` 加一个分支（画法写在 `DataCards.kt`），用 uikit 现成的组件画，不要在这里重新画一个。
3. `DslParserTest` 加用例：正常、缺数据、写错属性。参考 `chartOnlyShowsBoundData`。
4. `OpsCard.VERSION` 加 1（运营楼层用同一套组件，旧版本要能认出自己不支持）；`domain/genui/CardSamples.kt` 加一张示例（漏了单测会失败），在「调试面板 → 卡片联调」里看浅色和深色的效果。
5. 提示词由登记表自动生成，不用改。

### 改已有页面
先从头到尾读完这个文件，再改。只动需要的部分。文件接近 600 行时把一块界面拆成同目录的新文件。

### 新组件
1. 先查 [components.md](../modules/components.md)，差一点就给已有组件加参数（加在末尾、有默认值，不影响现有调用）。
2. 只有一个页面用的，写成那个页面目录下的 `private` / `internal` 函数，不要放进 uikit。
3. 两个以上业务会用的才放 `shared-uikit/.../uikit/components/`，按[组件规范](component-guidelines.md)写，并在 `ui/toolbox/catalog/` 登记演示、运行 `python3 tools/docs/gen_components.py`。

### 新图标
1. 先在 [MingCute](https://www.mingcute.com) 找，在 `tools/icons/icons.json` 对应分类里写 `"名字": "m:图标名"`（不带 `-line` / `-fill`，实心选中态自动带上，线条会从 2 收细到 1.5）。
2. 没有合适的（多为车控）才自绘：写 `"名字": "d:路径"`，24×24 网格、内容占 3–21、只有描边（线宽 1.5、圆头圆角由代码画），细节之间至少留 2。
3. 执行 `cd tools/icons && npm i && npm run gen`，用 `scripts/preview.sh 'component_demo?id=icons'` 看和旁边的图标粗细、大小是否一致。

不能用字符、emoji、图片代替，不能混用别的图标库，也不能照描其他 App 的图标。

### 新原生能力
**先告诉用户方案并等确认。** 步骤见 [add-native-capability](add-native-capability.md)。三端缺一端检查就不通过。你无法在本机验证的端要说明。

### 修 bug
1. 先说清现象、复现步骤、你认为的原因和依据（代码位置或日志）。没有依据就先加日志或写测试，不要猜着改。
2. domain / core 的问题：先写一条失败的测试，再改到通过。界面的问题：先用 `scripts/preview.sh` 复现（支持点击、滑动）。
3. 改原因，不改表象：不要用加 `delay`、加 `try-catch`、加空判断来掩盖。
4. 搜一下同样的写法别处有没有，有就列出来告诉用户。

### 升级依赖、改构建脚本
**先问用户。** 步骤和三端对应关系见 [DEPENDENCIES](../DEPENDENCIES.md)。

## 2. 错误写法对照

标 ✓ 的检查脚本会拦下来，其余的要靠自己注意。

| 错误 | 正确 | 原因 |
|---|---|---|
| `import androidx.compose.ui.Modifier` ✓ | `import com.tencent.kuikly.compose.ui.Modifier` | 只有 `androidx.compose.runtime.*` 用官方包 |
| `import com.tencent.kuikly.compose.material3.Text` ✓ | `import com.carai.app.uikit.components.Text`，参数一样 | 原版居中、右对齐的文字在鸿蒙上会偏 |
| `Text(s, color = Color.Black, fontSize = 16.sp)` ✓ | `BodyText(s)` / `TitleText(s)` / `HintText(s)`（`ui/common/Texts.kt`） | 深色模式和字号设置会失效 |
| `Text("我的订单")` ✓ | 文案加到 `shared-core/i18n/` 的每个语言文件，写 `Text(i18n("common_my_orders"))` | 不能翻译，见 [i18n](../modules/i18n.md) |
| 顶层 `val tabs = listOf(i18n("x"))`、`remember { i18n("x") }` ✓ | `val tabs get() = listOf(i18n("x"))` | 切换语言后还是旧的 |
| `material3` 的 `Button` / `Card` / `TextField` ✓ | `AppButton` / `AppCard` / `AppTextField` | 样式统一 |
| `Dialog` / `ModalBottomSheet` ✓ | `LocalOverlay.current` 的 `toast` / `confirm` / `actionSheet` / `withLoading` | 系统弹窗会盖住提示、没有退场动画 |
| `if (show) XxxSheet()` | `XxxSheet(visible = show, ...)` | 前者没有消失动画 |
| `rememberCoroutineScope()` ✓ | `rememberSafeScope()` | 未捕获的异常会让页面停住 |
| `scope.launch(Dispatchers.IO) { ... }` ✓ | `scope.launch { ... }` | 接口本来就不阻塞；切线程后不能调原生模块和改状态 |
| 页面里 `graph.apiClient.get(...)` ✓ | `graph.模块.xxxRepository.yyy()` | 页面不管请求细节 |
| `repo.cancel(id).onSuccess { events.post(..) }` | `session.sameLogin { repo.cancel(id) }.onSuccess { events.post(..) }` | 等结果时可能换了账号，旧账号的结果会发给新账号的页面 |
| `kv.putString("xxx.$userId", ..)` | `core.accounts.current.putString("xxx", ..)` | 每个账号单独一份存储，注销时整个清空，不会漏删也不会误删别人的 |
| 新的 Repository / UseCase 写进 `AppGraph` ✓ | 写进本模块的 `XxxGraph` | `AppGraph` 只列模块，否则业务越多它越长 |
| 业务类的构造函数收整个 `AppGraph` ✓ | 用到什么传什么，别的模块传 `XxxApi` | 看构造函数就知道依赖了谁 |
| 自己写 `loading` / `error` / `list` 三个状态 | 单个对象 `rememberResource { } + StateView`，列表 `Paginator + PagingList` | 已处理重试、空状态、去重 |
| `try { repo.list() } catch (e: Exception) { }` ✓（空 catch） | `repo.list().onSuccess { }.onFailure { overlay.showError(it) }` | Repository 不抛异常，返回 `AppResult` |
| `catch (e: Throwable)` 包住挂起函数 | `appCatching { }` | 会把协程取消也吞掉，页面关了还在跑 |
| `result.getOrNull()!!`（测试以外） | `onSuccess { }` 或 `?: return` | 失败时崩溃 |
| 页面里 `var user by remember { ... }` 存一份登录态 / 车辆 | `graph.sessionManager.state.collectAsState()`、`graph.vehicles.garage.collectAsState()` | 两份数据迟早不一致 |
| 只发请求、失败没有提示 | 每个请求都处理失败，按钮提交期间 `AppButton(loading = submitting)` | 用户以为没反应 |
| `Modifier.clickable { }` 触发跳转或提交 | `Modifier.throttleClick { }`，或直接用 `AppButton` / `ListItem` / `AppCard(onClick)` | 连点会打开两次 |
| `Router.push("order_detail")` ✓ | `Router.push(Pages.ORDER_DETAIL, mapOf("id" to id))` | 名称写错编译发现不了 |
| 跳转前 `if (loggedIn) push else 登录页` | 路由表写 `requires = setOf(LoginRequired)`；按钮用 `if (Router.ensure(LoginRequired)) { }` | 登录后自动回到原来的操作 |
| 在 `Content()` 里直接发请求或跳转 | 放进 `LaunchedEffect(key) { }` 或点击回调 | 每次重组都会执行 |
| 自己画加载圈、「加载失败」、空图案，或写 `if (error != null) Text(..)` | `StateView` / `EmptyView` / `RetryRow` | 四种状态全 App 一个样，见 [组件规范](component-guidelines.md) |
| `LaunchedEffect(Unit) { load(id) }`，而 id 会变 | `LaunchedEffect(id) { load(id) }` | id 变了不会重新加载 |
| `AppTextField(state.text, vm::setText)`，字存在 ViewModel 的 `StateFlow` 里 | 页面 `var text by remember { mutableStateOf("") }`，提交时传给 ViewModel | 旧文字可能写回输入框，打断中文输入 |
| `items(list) { }` | `items(list, key = { it.id }) { }` | 数据变化时错位、闪烁 |
| `Column` 里 `forEach` 几十条以上 | `LazyColumn` / `PagingList` | 一次全创建，卡顿 |
| `animateDpAsState` 改高度、宽度、边距 | 只动位移 / 缩放 / 透明度，见 [motion](motion.md) | 逐帧重新布局，卡顿 |
| `graphicsLayer { alpha = a }`，`a` 是 `by` 委托 | 先 `val x = a`，再在里面用 `x` | 偶发没有动画 |
| `contentPadding = PaddingValues(16.dp)` | `readablePadding(top = 12.dp, bottom = (bottomInset + 16).dp)` | 大屏排版；底部被系统手势条挡住 |
| `Clock.System.now()` ✓ | `graph.clock` / 注入的 `AppClock` | 没法测试 |
| `"%.2f".format(x)` ✓、手写价格距离格式 | `Formats.price / distance / count` | iOS / 鸿蒙没有 `format` |
| `println` ✓、日志里打手机号、token | `Logger("Tag").i(...)` | 泄露隐私 |
| `Regex("\\{(.*)}")` ✓ | `Regex("\\{(.*)\\}")` | 桌面测试通过，Android 上崩溃 |
| 金额用 `Double` 元 | `Long` 分，字段名 `xxxCents` | 精度丢失 |
| 只在 `libs.versions.toml` 加依赖 ✓ | 先问用户，再两个 toml、两份构建文件一起改 | 鸿蒙是另一套工具链 |
| `@Serializable` 类里写 `private companion object` | 常量放文件级 `private const val`，或用公开的 companion | 编译能过，运行时 `IllegalAccessError`：序列化器挂在 companion 上 |
| Mock 里先登记 `/posts` 再登记 `/search/posts` | 更长的路径先登记 | Mock 按路径末尾匹配，先登记的优先 |

## 3. 不知道 API 怎么写时
按顺序查，查到就停，**查不到就说查不到，不要编**：
1. 仓库现有用法：`git grep -n "名称" -- 'shared-*'`
2. 能力文档 [docs/modules/](../modules/README.md)、组件目录 [components.md](../modules/components.md)
3. Kuikly 缺哪些 API、参数差异：`.claude/rules/kuiklyComposeDSL.md`
4. Kuikly 源码：`.claude/skills/kuikly-compose-ui-framework/references/KuiklyUI/`（没有就让用户运行 `scripts/setup.sh`）。函数签名在 `compose/src/commonMain/`，示例在 `demo/src/commonMain/.../pages/compose/`

编译报 `Unresolved reference` 时，先查这个 API 在 Kuikly 里存不存在，不要换着 import 反复试。

## 4. 底座文件：业务一般不用改
范围、理由和业务可以改的地方，都在 [架构红线](../RULES.md) 第 1、2 节。做业务时觉得要改底座，多半是没找到现成的用法，先回到第 3 节；确实要改，先说明改什么、为什么、影响谁，等用户同意。改了会有「⚠ 改动了底座文件」的提醒，汇报里要写明。

## 5. 什么时候必须停下来问
- 需求有两种以上理解，而且做出来不一样
- 做业务时需要改底座文件、加依赖、删功能或删测试
- 接口文档没有给出字段或错误码
- 同一个问题改了两次还没好：说明试过什么、各自的报错、你现在的判断，不要继续堆补丁
- 要改的文件里有用户没提交的改动，且和你的任务冲突

## 6. 汇报格式
```
做了什么：一两句话
改了哪些文件：每个文件一行，说明为什么改
验证：逐条列出跑过的命令和结果
架构检查：结论（做业务功能、动底座时写，步骤见 .claude/skills/architecture-check/SKILL.md）
没验证：例如 iOS 编译、鸿蒙打包、真机
需要你决定 / 发现的其它问题：没有就写「无」
```
