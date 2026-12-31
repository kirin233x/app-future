# 购车 `domain.carsale`

## 职责
在售车型（全屏海报选车）、选配、心愿单、整车订单，以及爱车页顶部的切换。商城的商品订单不在这里，是 `domain.order`。

爱车页顶部固定两项：正在看的那辆的名称（没有车和订单时是「爱车」）和「购车」，车再多也不会挤。点车名展开一排横划卡：有事要办的订单、自己的车、其他订单，打开时停在正在看的那张。自己的车按「我的车库 → 排序」里拖动的顺序排，存在本机，按账号分开（`graph.vehicles.reorder`）。打开时先看现在开的车，没有车看订单，都没有就直接看购车；没登录也能看。

## 往横划卡里加一种东西
每一种是「一张卡 + 一个页面」，外框 `CarHome` 负责切换、保活和停止，不用管生命周期。以家充桩为例：
1. 数据：在它自己的业务模块里实现 `CarSlot`（只要一个不重复的 `key`），数据放 `KeptData`。
2. 界面：在 `ui/main/HomeSlots.kt` 照着 `orderSlot` 写一个，返回 `HomeSlot`：名称、卡片内容 `SlotCard`、页面 `HomePage`。
3. 在 `CarHome` 的 `order` 列表和 `when` 里各加一行。
4. 页面里用 `KeepFresh` 静默更新。

| 规则 | 做法 |
|---|---|
| 切换要快 | 看过的页面留着，最多 3 个，再多的放掉最久没看的；几辆车共用一个页面，3D 车只加载一次 |
| 不反复加载 | 数据全 App 一份，切换、返回都先显示已有的 |
| 静默更新 | 看得见时检查：车况 1 分钟、整车订单 5 分钟、在售车型 30 分钟；不出现加载中，失败不提示 |
| 看不见就停 | 切到别的卡、别的 Tab、进后台、被新页面盖住，都停止更新和动画 |

## 从外部打开
| 看什么 | scheme | https | 要登录 |
|---|---|---|---|
| 某一款车 | `carai://car_model?id=X7` | `/models/X7` | 否 |
| 选车，可先看某个分类 | `carai://car_model?category=SUV` | `/models` | 否 |
| 选配某款车 | `carai://car_config?model=X7` | `/models/X7/config` | 否 |
| 某张整车订单 | `carai://car_order?id=CO20261201` | `/car-orders/CO20261201` | 是 |
| 最近一张在等的订单 | `carai://car_order` | `/car-orders` | 是 |
| 某辆自己的车 | `carai://car?vin=<车架号>` | 不提供 | 是 |
| 预约试驾某款车 | `carai://booking?type=test_drive&model=X7` | `/booking/test_drive?model=X7` | 是 |

- https 地址前面加域名（现在是占位的 `app.example.com`，见 [router](router.md)「接入域名」）。
- 要登录的，没登录时先去登录，完成后接着打开。返回都回到主页。
- 以前的 `carai://car_models` 还能用，会转到选车页。
- 车型 id 不分大小写；下架的提示一句，显示别的车。订单不存在、不是自己的，显示「未找到该订单」。
- 车辆链接只能切到自己车库里的车。车架号是个人信息，不放进 https 链接，免得留在网站的访问日志里。
- 「我的车库」`car_bays`、心愿单 `car_wishes`、分享订单 `car_order_share` 只在 App 里用，不对外。

## 对外接口
| 接口 | 说明 |
|---|---|
| `graph.carSale.models` | 全部在售车型，不用登录；`KeptData`，加载一次全 App 共用，页面里用 `rememberKept` |
| `graph.carSale.orders: CarOrders` | 我的整车订单，全 App 一份。`waiting` 是还在等的；`ensure()` 有就直接用，`refresh()`、`load(id)` 才请求，`freshen()` 旧了才请求，打开付款网页前调 `expire()`；退出登录时清空 |
| `SaleModel.quote(config)` | 按现在的选项算总价；选过的项下架了换成标配，`changed` 为 true |
| `SaleModel.orderLink(config)` | 下定网页的地址，带选项 id，不带价格 |
| `graph.carSale.wishes: WishList` | 心愿单：`save(quote, replaceId)`、`remove(id)`、`contains(config)`。只存在本机，按账号分开，同一套配置只留一份，最多 20 条 |
| `CarOrder.daysLeft(today)` | 离预计交付还有几天 |
| `CarSaleGraph.lastModel` | 上次看到哪一款，按账号记住 |
| `carSlots(..)`、`preferred(..)`、`switcherOrder()` | 有哪些能切换的、先看哪个、横划卡的顺序 |
| `Flags.CAR_SHOWROOM` | 远程开关，关掉后没有「购车」 |

界面在 `ui/carsale`（选车、选配、心愿单、订单、分享海报），爱车页的外框 `CarHome` 和车库页在 `ui/main`，因为它们同时用到爱车和购车两个模块。

## 接口约定（现在是 Mock，要后端确认）
| 接口 | 返回 |
|---|---|
| `GET /car-models` | `SaleModel` 列表，顺序就是海报的顺序 |
| `GET /car-orders` | `CarOrder` 列表，新的在前；要登录 |
| `GET /car-orders/{id}` | 一张订单；不存在或不是自己的返回 `40401` |

- `stage`：`placed` 下定、`locked` 锁定、`producing` 生产、`shipping` 运输、`ready` 交付、`delivered` 已提车、`closed` 已取消。认不出的新状态照样显示订单，不显示进度。
- `todos[].urgent`：有截止时间、不办会影响提车的才设为 true，它会出现在爱车页控车的上面。
- `todos[].link`、`detailUrl`、`orderUrl`、`contractUrl`：App 链接或网页。下定、支付、合同都是打开网页。
- 下定网页收到 `model`、`trim`、`paint`、`wheel`、`interior` 五个选项 id，价格由服务端重新算。
- `trims[].priceCents` 是整车价，`paints`、`wheels`、`interiors` 的是加价，单位都是分。没有 `trims` 或 `paints` 的车不能选配，只能预约试驾。
- `deliveryDate` 是 `yyyy-MM-dd`，用来算还有几天；其他日期和起售价是直接显示的文字，由服务端排好。
- `modelId`：分享订单时，二维码打开的是这款车。海报上不放订单号、价格、付款状态和交付中心。
- 预约试驾的 `POST /bookings` 多了 `modelId`，可以为空。

## 图片要求
| 图 | 要求 |
|---|---|
| 海报 `posterUrl` | 竖版，不小于 1080 × 2340；车身中心在 60% 高度；上下各 25% 留干净，放文字和按钮；四周多留 10% 给裁切 |
| 大屏海报 `widePosterUrl` | 横版，可以没有：没有时裁剪竖版的，车会很大 |
| `lightPoster` | 海报是浅色的设为 true，文字和底部导航换成深色 |
| 线稿 `sketchUrl`、车图 `imageUrl` | 透明底，宽高比 5:2，同一个角度、同样大小，叠在一起要对得上 |

`assets/carsale/` 是用演示车模渲染的示例，只给 Mock 用，上架前删掉。

## 限制
- 支付、下定、合同网页的地址是占位，要后端和 H5 提供。
- 心愿单没有后端接口，换手机不会同步；接口有了以后只改 `WishList`。
- 海报、线稿是图片，不能转动；爱车页自己的车仍然是 3D。
