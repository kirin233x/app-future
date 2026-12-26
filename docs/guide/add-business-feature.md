# 新增一个业务模块（以「车辆列表」为例）

> 先用脚手架生成：`python3 tools/new/new.py feature <英文名> <中文名>`，下面的 1～4 步它都会做好。本页解释每一步在做什么。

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
后端未就绪：新建 `domain/api/mock/XxxMock.kt`，写 `route(HttpMethod.GET, "/vehicles/{vin}") { req -> ok(...) }`，并在 `MockApi.install` 里登记（`useMockApi = true` 时生效）。

## 2. 接入 AppGraph
```kotlin
val vehicleRepository: VehicleRepository by lazy { RemoteVehicleRepository(apiClient) }
```

## 3. 单测
```kotlin
val g = AppGraph(CoreGraph.forTest(httpEngine = MockHttpEngine().on(HttpMethod.GET, "/vehicles") { MockHttpEngine.json(200, """{"code":0,"data":[]}""") }), AppConfig(useMockApi = false))
assertTrue(g.vehicleRepository.list() is AppResult.Success)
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
            overlay.withLoading { graph.vehicleRepository.list() }
                .onSuccess { list = it }.onFailure { overlay.toast(it.userMessage) }
        }
        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar("我的车辆", topInset)
            list.forEach { v -> ListItem(v.name, Masker.plate(v.plate)) { graph.core.tracker.click("vehicle_item"); Router.push(Pages.VEHICLE_DETAIL, mapOf("vin" to v.vin)) } }
        }
    }
}
```

## 检查清单
- [ ] 颜色 / 字号来自 `AppColors` / `AppFonts`
- [ ] 网络走 `graph.apiClient`，错误用 `userMessage` 提示
- [ ] 敏感字段展示用 `Masker`
- [ ] 关键操作埋点（`tracker.click / track`）
- [ ] 需要登录 / 协议 / 绑车的页面在路由表标 `requires = setOf(LoginRequired, …)`，按钮用 `Router.ensure(...)`
- [ ] 单测覆盖 Repository / UseCase
