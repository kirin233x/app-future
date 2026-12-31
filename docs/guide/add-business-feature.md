# 新增一个业务模块（以「车辆列表」为例）

> 先用脚手架生成：`python3 tools/new/new.py feature <英文名> <中文名>`，下面的 1～4 步它都会做好。属于现有业务（比如给精选加东西）时，写进那个模块的包和它的 `XxxGraph`，不用建新模块。本页解释每一步在做什么。

> 新模块自动和其他业务隔离：要用别的模块（当前车、屏蔽名单……）或给别人用，见 [模块之间怎么交互](module-interaction.md)。

## 1. domain：Model / Repository / UseCase
`shared-domain/.../vehicle/`
```kotlin
@Serializable data class Vehicle(val vin: String, val name: String, val plate: String)

interface VehicleRepository { suspend fun list(): AppResult<List<Vehicle>> }

class RemoteVehicleRepository(private val http: HttpClient) : VehicleRepository {
    override suspend fun list() = http.get<ApiEnvelope<List<Vehicle>>>("/vehicles").flatMap { it.unwrap() }
}
```
后端未就绪：新建 `domain/api/mock/XxxMock.kt`，写 `route(HttpMethod.GET, "/vehicles/{vin}") { req -> ok(...) }`，并在 `MockApi.install` 里加一行 `group("业务名") { … }`（`useMockApi = true` 时生效）。

## 2. 模块容器
每个业务模块有一个自己的容器，Repository / UseCase / ViewModel 都登记在这里：
```kotlin
// domain/vehicle/VehicleGraph.kt
/** 我的车辆 */
class VehicleGraph(private val ctx: ModuleContext) : ModuleGraph() {
    val vehicleRepository: VehicleRepository by lazy { RemoteVehicleRepository(ctx.apiClient) }
}

// AppGraph：创建模块，并加进 modules。以后这个业务再怎么长，都不用再改 AppGraph
val vehicle by lazy { VehicleGraph(ctx) }
private val modules: List<ModuleGraph> by lazy { listOf(…, vehicle) }
```
`ctx` 里只有公共依赖（`core`、`apiClient`、`session`、`env`）。要用别的业务模块，在构造函数里写明它的接口，例如 `class CommunityGraph(ctx, messageApi: MessageApi, browsingApi: BrowsingApi)`，看构造函数就知道这个模块依赖了谁。

要接入公共设施时，覆盖对应的成员，`AppGraph` 会自动接上：

| 要做什么 | 覆盖 | 例子 |
|---|---|---|
| 让助手能用 | `skills` | `ServiceGraph` |
| 给网页调用 | `webModules` | `CarGraph` |
| 断网时排队的操作 | `offlineHandlers` | `CommunityGraph` |
| 启动后要跑的后台工作 | `startupTasks`，要联网的加 `needsPrivacy = true`（[startup](../modules/startup.md)） | `MessageGraph`（刷新未读数）、`CarGraph`（充电进度通知） |

## 3. 单测
```kotlin
val g = AppGraph(CoreGraph.forTest(httpEngine = MockHttpEngine().on(HttpMethod.GET, "/vehicles") { MockHttpEngine.json(200, """{"code":0,"data":[]}""") }), AppConfig(useMockApi = false))
assertTrue(g.vehicle.vehicleRepository.list() is AppResult.Success)
```

## 4. 页面
```kotlin
// ui/router/Pages.kt
const val VEHICLES = "vehicles"
RouteMeta(Pages.VEHICLES, "我的车辆", requires = setOf(LoginRequired))

// ui/vehicle/VehicleListPage.kt
@Page(Pages.VEHICLES)
internal class VehicleListPage : AppPage() {
    @Composable
    override fun Content() {
        val overlay = LocalOverlay.current
        var list by remember { mutableStateOf<List<Vehicle>>(emptyList()) }
        LaunchedEffect(Unit) {
            overlay.withLoading { graph.vehicle.vehicleRepository.list() }
                .onSuccess { list = it }.onFailure { overlay.showError(it) }
        }
        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(i18n("common_my_vehicles"), topInset)   // 文案在 shared-core/i18n/*.json
            list.forEach { v -> ListItem(v.name, Masker.plate(v.plate)) { graph.core.tracker.click("vehicle_item"); Router.push(Pages.VEHICLE_DETAIL, mapOf("vin" to v.vin)) } }
        }
    }
}
```

## 检查清单
- [ ] 颜色 / 字号来自 `AppColors` / `AppFonts`
- [ ] 网络走 Repository（`ctx.apiClient`），错误用 `overlay.showError(it)` 提示
- [ ] 敏感字段展示用 `Masker`
- [ ] 关键操作埋点（`tracker.click / track`）
- [ ] 需要登录 / 协议 / 绑车的页面在路由表标 `requires = setOf(LoginRequired, …)`，按钮用 `Router.ensure(...)`
- [ ] 单测覆盖 Repository / UseCase
