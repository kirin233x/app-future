# 购车 `domain.carsale`

## 职责
在售车型（全屏海报选车）、整车订单，以及爱车页顶部的「车位」。商城的商品订单不在这里，是 `domain.order`。

爱车页一次只看一辆车：开着的车、在等的车（整车订单）、选一辆新车。打开时先看现在开的车，没有车看订单，都没有就看选车；没登录也能选车。

## 从外部打开
| 看什么 | scheme | https | 要登录 |
|---|---|---|---|
| 某一款车 | `carai://car_model?id=X7` | `/models/X7` | 否 |
| 全部车型，可按分类 | `carai://car_models?category=SUV` | `/models` | 否 |
| 某张整车订单 | `carai://car_order?id=CO20261201` | `/car-orders/CO20261201` | 是 |
| 最近一张在等的订单 | `carai://car_order` | `/car-orders` | 是 |
| 某辆自己的车 | `carai://car?vin=<车架号>` | 不提供 | 是 |
| 预约试驾某款车 | `carai://booking?type=test_drive&model=X7` | `/booking/test_drive?model=X7` | 是 |

- https 地址前面加域名（现在是占位的 `app.example.com`，见 [router](router.md)「接入域名」）。
- 要登录的，没登录时先去登录，完成后接着打开。返回都回到主页。
- 车型 id 不分大小写；下架的提示一句，显示别的车。订单不存在、不是自己的，显示「没有找到这张订单」。
- 车辆链接只能切到自己车库里的车。车架号是个人信息，不放进 https 链接，免得留在网站的访问日志里。
- 「我的车库」`car_bays` 是 App 里切车用的，不对外。

## 对外接口
| 接口 | 说明 |
|---|---|
| `graph.carSale.models` | 全部在售车型，不用登录；`KeptData`，加载一次全 App 共用，页面里用 `rememberKept` |
| `graph.carSale.orders: CarOrders` | 我的整车订单，全 App 一份。`waiting` 是还在等的；`ensure()` 有就直接用，`refresh()`、`load(id)` 才请求，打开付款网页前调 `expire()`；退出登录时清空 |
| `CarSaleGraph.lastModel` | 上次看到哪一款，按账号记住 |
| `carSlots(..)`、`preferred(..)`、`shownIn(..)` | 有哪些车位、先看哪个、放不下时显示哪几个 |
| `Flags.CAR_SHOWROOM` | 远程开关，关掉后没有「选车」 |

界面在 `ui/carsale`（海报、详情、订单），爱车页的外框 `CarHome` 和车库页在 `ui/main`，因为它们同时用到爱车和购车两个模块。

## 接口约定（现在是 Mock，要后端确认）
| 接口 | 返回 |
|---|---|
| `GET /car-models` | `SaleModel` 列表，顺序就是海报的顺序 |
| `GET /car-orders` | `CarOrder` 列表，新的在前；要登录 |
| `GET /car-orders/{id}` | 一张订单；不存在或不是自己的返回 `40401` |

- `stage`：`placed` 下定、`locked` 锁定、`producing` 生产、`shipping` 运输、`ready` 交付、`delivered` 已提车、`closed` 已取消。认不出的新状态照样显示订单，不显示进度。
- `todos[].urgent`：有截止时间、不办会影响提车的才设为 true，它会出现在爱车页控车的上面。
- `todos[].link`、`configUrl`、`contractUrl`：App 链接或网页。支付、选配、合同现在都是打开网页。
- 价格、日期都是直接显示的文字，由服务端排好。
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
- 支付、选配、合同网页的地址是占位，要后端和 H5 提供。
- 置换估价没有接口，现在是去预约到店。
- 海报、线稿是图片，不能转动；爱车页自己的车仍然是 3D。
