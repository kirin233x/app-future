# 模块之间怎么交互

业务模块（爱车、精选、社区、服务、消息、我的……）**不能直接引用彼此的代码**。要用别的模块的东西，只能走下面四种方式。`python3 tools/check/rules.py` 会自动检查，违反时提交不了。

```
   精选 mall            服务 service           社区 community        ← 使用方：只认识接口
      │                    │                      │
      └──────────┬─────────┴──────────┬───────────┘
                 ▼                    ▼
        domain/contract        core.events / Router / ui/contract    ← 约定：接口 + 简单数据 + 事件
                 ▲                    ▲
      ┌──────────┴─────────┬──────────┴───────────┐
   爱车 vehicle          消息 message           我的 user             ← 提供方：实现留在自己包里

   AppGraph、ui/runtime/ModuleAssembly、ui/main：组装的地方，只有它们同时认识双方
```

这样改爱车内部（换接口、拆类、改字段）时，只要 `CarApi` 不变，别的模块一行都不用动。

## 选哪一种

| 我想…… | 用什么 | 例子 |
|---|---|---|
| 读别的模块的数据，或让它做一件事 | **接口** `domain/contract/XxxApi`，页面里 `graph.xxxApi` | 商品详情读当前的车；充电站页把目的地发到车 |
| 知道别的模块**刚发生了**什么 | **事件** `core.events`，事件类写在 `domain/contract` | 屏蔽了某人 `AuthorBlocked`，评价列表随即刷新 |
| 打开别的模块的页面，或让用户在那里选一个结果带回来 | **路由** `Router.push(Pages.X, params)` / `pushForResult` | 预约页去绑车；下单页去选地址 |
| 把别的模块的一整块界面嵌进我的页面 | **界面插槽** `ui/contract/ModuleViews` | 「我的收藏」里嵌精选的商品列表 |

从上往下选，能用前面的就不用后面的。拿不准时问自己：
- 要的是「现在是什么」→ 接口；要的是「刚才变了」→ 事件。事件没有粘性，订阅之前发出的收不到，**不能靠事件传递当前值**。
- 只是跳过去看 → 路由，不要用插槽。
- 两个模块都要用、又不属于任何一方的东西（举报菜单、时间选择、地图选择）→ 直接放 `ui/common`，不算跨模块。

## 现有接口

| 接口 | 提供方 | 能做什么 |
|---|---|---|
| `graph.carApi` `CarApi` | 爱车 | 车库和当前车（名称、车型、车牌）、发送目的地到车 |
| `graph.messageApi` `MessageApi` | 消息 | 未读数、屏蔽名单与屏蔽 / 解除、「用车提醒」开关 |
| `graph.communityApi` `CommunityApi` | 社区 | 举报内容 |
| `graph.browsingApi` `BrowsingApi` | 我的 | 记一条浏览记录 |
| `ModuleViews.favoriteProducts` | 精选 | 我收藏的商品列表 |

## 用别的模块：完整例子

商品详情要提示「适不适配我的车」。精选不引用 `vehicle` 包，只认识 `CarApi` 和 `CarBrief`：

```kotlin
// domain/mall/ProductFit.kt：判断规则属于精选，放在精选里
fun Product.fitFor(car: CarBrief?): ProductFit? = …

// ui/mall/ProductDetailPage.kt
val garage by graph.carApi.garage.collectAsState(graph.carApi.garageNow)   // 换车后自动更新
when (val fit = p.fitFor(garage.current)) {
    is ProductFit.Fits -> NoticeBar("适配你的「${fit.car.name}」", …)
    …
}
```

没登录、没绑车时 `current` 是 null，使用方要处理好这种情况，不能假设一定有车。从通知或链接直接进来时车库可能还没加载，要用到车的页面在 `LaunchedEffect` 里先调 `carApi.ensureLoaded()`（登录后才调），漏了的话数据会一直是空的。

## 给别的模块开一个新接口

以「服务页要显示有几张可用优惠券」为例（优惠券在精选）：

1. **先看有没有现成的**：上面的表和 `domain/contract/`。差一点就在原接口上加一个方法。
2. 在 `domain/contract/` 写接口。一个模块一个文件，只放**接口、不可变的数据类、事件**：
   ```kotlin
   /** 精选模块对外提供的能力。用 `graph.mallApi` */
   interface MallApi { suspend fun usableCouponCount(): AppResult<Int> }
   ```
3. 在提供方自己的包里写实现（`mall/MallApiImpl.kt`），把内部的类型转成接口里的类型。
4. 在提供方的 `MallGraph` 里 `val api: MallApi by lazy { MallApiImpl(benefitRepository) }`，再到 `AppGraph` 的「模块对外接口」一节加一行，**写明接口类型**：`val mallApi: MallApi get() = mall.api`。
   使用方的 domain 代码要用它：在使用方 `XxxGraph` 的构造函数加参数 `mallApi: MallApi`，`AppGraph` 创建时传入。两个模块互相要对方的接口时，构造函数里改收 `() -> XxxApi`，否则启动会死循环；先想想是不是边界划错了
5. 在 `ModuleContractTest` 加一条测试，更新上面「现有接口」的表。

界面插槽同理：在 `ui/contract/ModuleViews.kt` 声明，在 `ui/runtime/ModuleAssembly.kt` 装上实现。

### 接口怎么写才不会变乱
- **只给对方真正要用的**，不要把内部的 Model 原样搬出来。`CarBrief` 只有四个字段，车况、位置都不在里面。
- 持续变化的值给一对：`val x: Flow<T>` 和 `val xNow: T`（首帧就有值，不闪）；会失败的操作返回 `AppResult`。
- 不要在接口里出现 Repository、Manager、网络请求体，也不要出现界面类型。
- 只有自己模块用的方法不要放进来。
- 改名、删方法会影响所有使用方，先告诉用户。

## 检查规则

`tools/check/modules.py`：
- 一个包就是一个模块，`domain/xxx` 和 `ui/xxx` 同名算同一个。**新业务不用登记，自动隔离。**
- 几个包属于同一块业务时合成一组（`GROUPS`），组内可以互相用：爱车 = vehicle + charging + scene + sentry + ota + trip + report；精选 = mall + order + benefit；我的 = user + feedback。
- 公共能力（登录态、协议、上传、`ui/common`……）谁都能用，但它们不能反过来引用业务模块。
- 每个模块的东西登记在自己的 `XxxGraph` 里。`AppGraph` 里出现业务的 Repository / UseCase，或模块漏加进 `modules`，都会被拦下；业务代码也不能拿整个 `AppGraph`。
- 除了 import，`graph.vehicles`、`graph.mall` 这样从容器里直接拿别的模块的东西也会被拦下。

报错时**不要**把包加进 `GROUPS` 或 `BASE` 来绕过：那等于把两个模块合成一个，要先问用户。

| ✗ 错误 | ✓ 正确 |
|---|---|
| 精选里 `graph.vehicles.garage` | `graph.carApi.garage` |
| 精选里 `import …domain.vehicle.Vehicle` | `import …domain.contract.CarBrief` |
| 社区里 `import …ui.mall.ProductCard` | `ModuleViews.favoriteProducts`，或跳转到精选的页面 |
| 为了传当前车，每次换车发一个事件 | `carApi.garage`，订阅的一刻就有值 |
| 两个模块各存一份当前车，互相同步 | 数据只在爱车里，别人通过接口读 |
| 在 `ui/common` 里调 `graph.mall.orderRepository` | 公共代码不认识业务：做成参数传进来，或走接口 |
