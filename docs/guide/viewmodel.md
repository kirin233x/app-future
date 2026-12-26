# 页面状态放哪里：直接写，还是用 ViewModel

```
页面（ui/xxx）             展示、弹提示、跳转、登录等前置条件
   ↓
ViewModel（domain/xxx）    可选：复杂页面的状态和操作
   ↓
UseCase（domain/xxx）      可选：有校验，或要组合几个步骤
   ↓
Repository（domain/xxx）   一个业务的接口请求和缓存
   ↓
graph.apiClient
```

状态往上走（`StateFlow`），操作往下走（调用方法）。每一层只认识下一层，**能不要的层就不要**。

## 什么时候用 ViewModel

| 页面 | 写法 |
|---|---|
| 进页面加载、展示，最多一两个简单操作 | 直接写：`rememberResource` / `Paginator` + Repository |
| 有 3 个以上会改数据的操作，或 6 个以上状态，或几个状态要一起变 | 用 ViewModel |
| 数据要给好几个页面用（车辆、登录态、未读数） | 不是 ViewModel，写成模块 `XxxGraph` 里的管理类，参考 `VehicleManager` |

`python3 tools/check/arch.py` 会列出该用而没用的页面。

## 怎么写

按页面类型选一个最像的照着写，页面、ViewModel、单测各一个文件：

| 类型 | ViewModel | 页面 |
|---|---|---|
| 详情 + 评论列表 + 事件同步 | `domain/community/PostDetailViewModel.kt` | `ui/community/PostDetailPage.kt` |
| 表单：选择器 + 提交，用到别的模块的数据 | `domain/service/BookingViewModel.kt` | `ui/service/BookingPage.kt` |
| 表单：长文字 + 草稿自动保存 | `domain/feedback/FeedbackViewModel.kt` | `ui/feedback/FeedbackPage.kt` |
| 操作全局状态（车库） | `domain/vehicle/GarageViewModel.kt` | `ui/car/GaragePage.kt` |

1. **ViewModel 放在 domain 对应的模块里** ✓，纯 Kotlin，不认识 Compose。页面改用原生写时也能用。
```kotlin
data class PostDetailState(val post: Post? = null, val error: AppError? = null, val closed: Boolean = false)

class PostDetailViewModel(private val postId: String, private val scope: CoroutineScope, private val repo: CommunityRepository, …) {
    private val _state = MutableStateFlow(PostDetailState())
    val state: StateFlow<PostDetailState> = _state.asStateFlow()
    init { load() }
    fun load() { … }                                     // 加载：结果写进 state
    suspend fun like(): AppResult<Post> = …              // 操作：返回结果，页面决定怎么提示
}
```
2. 在本模块的 `XxxGraph` 里加一个创建函数（参考 `CommunityGraph.postDetailViewModel`），依赖都从构造函数传入。
3. 页面里创建，`id` 变化或离开页面时自动停止：
```kotlin
val vm = rememberViewModel(id) { scope -> graph.community.postDetailViewModel(id, scope) }
val state by vm.state.collectAsState()
StateView(LoadState.of(state.post, state.error), onRetry = vm::load) { … }
overlay.withLoading { vm.delete() }.onFailure { overlay.toast(it.userMessage) }
```
4. 写单测 ✓：加载成功、失败后重试、每个操作、别处的变化会不会同步过来。

## 约定
- 弹提示、确认框、跳转、`Router.ensure` 都在页面里，ViewModel 不碰。
- 一份数据只有一个更新入口。样板里帖子只在收到 `PostChanged` 时更新，不在每个操作里各改一次。
- 不写 ViewModel 基类，也不用官方的 `androidx.lifecycle.ViewModel`：这里只需要一个会自动取消的协程作用域。
- 只影响显示的状态（弹层开没开、图片翻到第几张）留在页面里。
- **输入框里的字用页面的 `mutableStateOf` 显示**，不要绑到 ViewModel 的 `StateFlow` 上：绕一圈回来的可能是旧文字，写回输入框会打断中文输入。提交时当参数传（`vm.submit(remark)`）；要自动存草稿时，每次变化同时告诉 ViewModel（`FeedbackPage` 的 `edit`）。
- 全局数据（车库、登录态）直接转发原来的 `StateFlow`（`val garage = vehicles.garage`），不要在 ViewModel 里另存一份。
- 提交用 `submitting` 防重复，`try / finally` 里复位，页面传给 `AppButton(loading = …)`。
- 能一眼看完的简单页面不加；页面变复杂、到了上面的标准再加。
