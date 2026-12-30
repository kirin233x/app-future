# 业务模块 `domain.*`

## 职责
四个 Tab 和「我的」的业务模型、接口与全局状态。纯 Kotlin，Kuikly 页面与原生页面共用；页面在 `shared-ui-kuikly` 的同名目录。

## 入口（页面里 `graph.xxx`）
每个业务模块一个容器，里面是它的 Repository、UseCase 和 ViewModel；全部成员直接看对应的 `XxxGraph.kt`。

| 模块 | 入口 | 主要内容 | 包 |
|---|---|---|---|
| 爱车 | `graph.car`（`CarGraph`）；车辆用 `graph.vehicles` | `vehicles`、`scenes`、`tripRepository`、`chargingHistoryRepository`、`sentryRepository`、`shares`、`software` | `domain.vehicle` 等 |
| 购车 | `graph.carSale`（`CarSaleGraph`） | `carSaleRepository`、`orders`，见 [car-sale](car-sale.md) | `domain.carsale` |
| 社区 | `graph.community`（`CommunityGraph`） | `communityRepository`、`authorRepository`、`toggleLike(post)`、`createPost(draft)`、`addComment(post, text)`、`postDetailViewModel` | `domain.community` |
| 精选 | `graph.mall`（`MallGraph`） | `mallRepository`、`reviewRepository`、`cart`（购物车，全局一份，角标也看它）、`buyNow(..)` / `checkout(行 id)`（确认订单页的两种来源）、`orderRepository`、`addressRepository`、`benefitRepository` | `domain.mall` `order` `benefit` |
| 服务 | `graph.service`（`ServiceGraph`） | `serviceRepository`、`createBooking(...)` | `domain.service` |
| 我的 | `graph.user`（`UserGraph`） | `userRepository`、`browsing`（看过的帖子和商品，只存本机、按账号隔离、最多 100 条）、`feedbackRepository`、`submitFeedback(request)` | `domain.user` `feedback` |
| 消息 | `graph.message`（`MessageGraph`） | `messages: MessageCenter`、`notificationSettings` | `domain.message` |

公共的在 `graph` 上：`agreements`、`sessionManager`、`uploadRepository.image(path, scene, onProgress)`（返回地址）、`uploadRepository.logs(paths)`（日志）、`assistant`、`web`，见 [assistant](assistant.md)、[web](web.md)。
怎么新增模块、接入助手 / 网页 / 离线 / 后台：[新增一个业务模块](../guide/add-business-feature.md)。

## 对外接口

### AgreementManager
| 接口 | 说明 |
|---|---|
| `isAccepted(a)` / `accept(a): Boolean` / `revoke(a)` | 按 `version` 判断；`perUser` 的协议未登录时不能同意 |
| `accepted: StateFlow` | 用于触发 UI 重组 |
| `addListener { agreement, accepted -> }` | 同意 / 撤回回调；隐私协议据此开关埋点 |

协议在 `Agreements` 里登记，**正文目前是占位文本**；内容有实质变化时 `version + 1`，用户会被要求重新同意。

### VehicleManager
| 接口 | 说明 |
|---|---|
| `garage: StateFlow<GarageState>` | `loaded` / `vehicles` / `current`；`loaded = false` 不等于没有车 |
| `status: StateFlow<VehicleStatus?>` | 当前车车况，先缓存后网络。读任何一块之前先看 `status.freshness(StatusPart.X, now)`，见下面「车况新不新」 |
| `running: StateFlow<List<RunningCommand>>` | 执行中的指令，含别的车；按钮 loading 用 `running.of(vin)`，页面里是 `runningCommands(graph, vin)`。车况刷新完才移除，所以放开按钮时显示的已经是新状态 |
| `refresh()` / `refreshStatus()` / `select(vin)` / `bind(vin)` / `unbind(vin)` | 退出或重新登录时状态自动清空，之前发起的请求晚到的结果会被丢弃；同一次登录里先发出、后返回的结果也不会盖掉新的。已经知道车况变了时用 `refreshStatus(fresh = true)` |
| `sendDestination(Destination)` | 把目的地发到车机，由车上的人确认后才开始导航。页面用 `rememberMapLauncher(graph)`，已经带这一项；传 `Place`，不传经纬度 |
| `order(command, temperature?)` | 准备一条指令：固定登录、车辆、参数，并检查现在能不能执行 |
| `control(order, approval?)` | 下发 → 受理 → 成功 / 失败 / 结果未知，结束后刷新车况；同一辆车上控制同一个东西的指令（开锁和上锁、空调开和关）不能同时执行，不同的车互不影响。一个 `order` 最多下发一次，用户又点了一次就重新 `order` |
| `checkResult(order)` | 结果未知（`error.isCommandUnknown`）时再查一次，不会重新下发。只查这个 `order` 自己的结果；记录没了是「不知道」，不会当成成功 |

新增控车按钮：`ControlCommand` 加指令，`ui/car/VehicleControls.kt` 加一条 `ControlSpec`。会影响人身或财产的指令写上 `warning`（给用户看的提醒），按钮、助手、用车场景都会先确认再验证身份，没有确认过的 `control` 会拒绝，见 [操作确认](verify.md#操作确认-graphapprover)。

**车型图**用 `VehicleArt(vehicle, status, now)`：优先用 `Vehicle.imageUrl`，没有、下载不到或图片坏了时用自绘插画。图片跟着车走，切车不会留下上一辆的图；App 里没有要下载解压的车型资源包。

**预约日期**是门店当地的日期，「最早明天」用 `graph.service.storeTime`（校准过的服务器时间 + 门店时区），不用手机的今天。提交带幂等键：断网后内容不变再点一次，不会约两次；同一辆车同一天重复预约由服务端拒绝（`40902`）。取消、改期失败后重新拉列表，以服务端为准。

**位置**统一用 `contract/Place`：手机 `graph.service.places.locate()`、车辆 `status.place(name)`、充电站和门店的 `place`。来源在 `source`，坐标系、精度、时间在 `location`；取坐标用 `gcj02`。接口里的坐标约定都是 GCJ-02，不合法或 (0, 0) 时 `place` 为 null，就不给导航按钮。`DEFAULT` 是定位不了时的默认位置，不是用户的位置，界面上要说明。
要用户选地点时打开 `Router.pushForResult<Place>(Pages.PLACE_PICKER)`：可以搜名称或整段地址，不给定位权限也能用。搜索和地址解析由服务端调地图服务商（`GET /places`），App 里不放地图密钥。

**指令的结果**（`CommandSender` 管流程，`CommandLedger` 管记录）：每次操作有自己的 `order.operationId`，一直不变，页面、助手都按它查结果。它同时是发给服务端的幂等键：一次操作最多下发一次，网络重试、换通道都用同一个。服务端受理后给的编号另外记，不会盖掉它。
- 查结果时断一下网不算失败；下发时回复丢了，用 id 去查，服务端没有这条才算失败。
- 等满 30 秒还没有结果、或中途关了页面，都是「结果未知」：不能说失败，也不自动重发。没有结果的记在本地，App 被系统结束后仍然记得，退出登录时删除；有结果的在内存里留 10 分钟、最多 50 条，过后再问是「不知道」。
- 上一次还没有结果时又操作同一个东西，先查上一次，再看这一次是什么：

| 这一次 | 上一次成功了 | 上一次没执行 | 还不知道 |
|---|---|---|---|
| 2 分钟内又点了一模一样的 | 直接算成功，不再发 | 重新发 | 不发，仍是「结果未知」 |
| 同一条指令但温度等参数不同，或过了 2 分钟，或中间反向操作过 | 照样发，不借用上一次的结果 | 照样发 | 不发，提示上一次还没有结果；超过 10 分钟不再拦 |
| 反过来的指令（开空调之后关） | 照样发 | 照样发 | 照样发 |

- 不管会不会重新发，高风险指令每次都要重新确认和验证身份。
- 指令成功但刷新车况失败，仍然是成功；会被改变的部分改成「没有上报」，不继续显示旧的。
- 从哪里发由 `CommandChannel` 列表决定，用第一个有授权（`requires`）并且连得上的。现在只有云端；接蓝牙钥匙时实现这个接口，放在 `CarGraph` 列表的云端前面。只有「确定没送出去」（`notSent`）才换下一个通道，发到一半断开只查结果，所以同一条指令不会从两个通道各发一次。
- **服务端要做到**：同一个 `Idempotency-Key` 只执行一次，并且能用它查结果；没有这条指令返回 `40401`；30 秒内送不到车就作废并返回失败，不能过一会儿才突然开锁。

**现在能不能执行**只问 `vehicle.blocked(command, status, now)`：依次看授权、车型能力、车况（行驶中不能开锁和开后备箱、电量低不能开哨兵），返回哪一类原因和给用户看的话。新条件加在 `Operability.kt`，按钮、助手、下发前的检查同时生效。`control` 在提交前会再判断一次，车况不够新就先刷新；判断不了的交给服务端，**服务端和车必须自己再检查**。

**车况新不新**：接口的 `reported` 写每一块（`StatusPart`：电量、门窗、空调、胎压、里程、位置、是否在行驶、可选功能）是车什么时候上报的。
- 10 分钟内是 `LIVE`；更早的是 `STALE`，只能连时间一起显示；没有的是 `UNKNOWN`，字段里是默认值，不能显示也不能判断。缓存里的旧车况按同样的规则变成过期。
- 需要用户留意的情况（胎压、低电量、没锁、车窗、后备箱）只在 `status.alerts()` 里判断，爱车页的提醒气泡和助手都用它；新增一种在 `StatusAlert` 加一项。
- 不是 `LIVE` 时，开关按钮不猜「反过来」是哪一个，让用户选；助手不说「车况正常」，也不在旧温度上加减。
- 页面里的当前时间用 `rememberNow(graph)`，一直开着的页面也会变成过期。

**车能做什么**由服务端按车型、配置、车机系统版本算好，放在车辆接口的 `features`；App 不维护车型表。没写的一律当作不支持，包括车锁、空调、车窗这些基础功能（`VehicleAbility`）。硬件有、但要升级系统才能用的放在 `upgrades`（`{"camp_mode": "3.2.0"}`），页面显示「升级到 3.2.0 后可用」。装好新系统后车库会自动刷新。
- 页面、助手、场景、下发检查都问 `vehicle.support(..)`（能用 / 要升级 / 不支持），不要按车型名判断。
- 能开关的可选功能（加热、除霜、哨兵、宠物 / 露营模式）登记在 `VehicleFeature`，车况的 `active` 说哪些开着；助手按它自动生成「打开 / 关闭」，新功能加一项和两条 `ControlCommand` 就都有了。

### 用车授权 `shares: ShareService`、`acceptInvite(id)`
| 接口 | 说明 |
|---|---|
| `list(vin)` / `revoke(vin, id)` | 发出去的授权；收回立即生效，不用验证身份 |
| `order(vin, id, request)` / `save(order, approval)` | 新增（`id` 为空）或修改，必须带 [`approval`](verify.md#操作确认-graphapprover) |

`vin` 是页面上显示的那辆车，中途换了车或不是自己的车会失败。接口层 `vehicleShareRepository` 是 `internal`，页面调不到。

车主按 `SharePermission`（控车、充电设置、位置、用车记录）和期限授权给别人的手机号；对方在「我的车辆」接受后，车出现在他的 `garage` 里，`role` 是 `FAMILY` 或 `GUEST`。

- 规则只有一条，在 `VehicleAccess.kt`：车主什么都能做；其他人（家庭成员、授权用户、以后新增的关系）都看 `permissions` 和到期时间，`role` 只影响怎么称呼。
- 用到某项权限的页面先看 `vehicle.allows(SharePermission.X, now)`，不允许就不显示；`VehicleManager` 的方法也会检查并给出原因。到期后不再显示车况，缓存里的也不显示。
- **服务端必须再检查一遍**，没有权限时返回错误码 `40301`：App 显示服务端给的原因，并马上重新拉车库。
- 没有授权位置时，服务端不能在车况里返回经纬度和地址。
- 新的隐私数据或能力要授权时，在 `SharePermission` 加一项，授权页自动多一个开关。
- 邀请的有效期、短信通知、最多几个人由服务端决定。

### 用车场景 `scenes: SceneService`
| 接口 | 说明 |
|---|---|
| `mine()` / `save(scene)` / `delete(id)` | 当前车的场景，按车保存在服务端 |
| `order(scene)` / `run(order, approval?) { progress -> }` | 有高风险步骤的要带 [`approval`](verify.md#操作确认-graphapprover)。服务端依次下发，App 只查询进度，离开页面不影响执行；有步骤失败时仍返回成功，看 `SceneRun.failed` |

- 执行后等不到结果、下发时断网，返回的错误满足 `isCommandUnknown`：车可能已经执行了，不能当成失败，也不要让用户再点一次。等结果时断一下网会继续等。
- 场景里能用的操作就是 `ControlCommand`，加了新指令这里自动能选，不用改页面。
- 有 `warning` 的指令：手动执行前先确认并验证身份；不能放进定时场景；助手遇到会打开页面，不直接执行。
- 定时由服务端或车端按车辆所在时区执行，手机不参与。推荐场景在 `SceneTemplates`。

按车查数据的新业务，用 `vehicles.currentFor(SharePermission.X)` 取当前车，绑车和授权检查都在里面。

### 充电统计与行程 `chargingHistoryRepository`、`tripRepository`
- `month(vin, YearMonth)` 返回一个月的全部充电记录、里程和用户填的价格；总电量、花费、`savedCents`（和油车比省了多少，估算）由 `ChargingMonth` 算，页面写明了算法。家里充电的花费由服务端按 `savePrices` 存的电价算。
- `trips(vin, cursor, size)` / `trip(vin, id)` / `delete(vin, id)`。行程含去过的地方，只存服务端，不缓存。按天合计用 `TripSummaries.of(TripRange.LAST_WEEK)`（助手用它回答「上周开了多少公里」）。行程轨迹图要接地图 SDK 后再加。
- 两者都需要 `SharePermission.RECORDS`。

### 车辆系统升级 `software: SoftwareService`
| 接口 | 说明 |
|---|---|
| `current()` | 当前车的系统版本和可以升级的版本 |
| `download(vin, version)` / `cancelSchedule(vin)` / `turnOffAutoInstall(vin)` | `vin` 是页面上显示的那辆车，中途换了车会失败 |
| `order(vin, plan)` / `install(order, approval)` | 必须带 [`approval`](verify.md#操作确认-graphapprover)。`InstallPlan.Once(version, atMillis)` 装一个版本（0 = 马上），`InstallPlan.EveryNight` 打开夜间自动升级 |

- 只有车主能用。App 自己的升级是 `graph.updates`，两者无关。
- 除 `order` 外都返回最新的 `VehicleSoftware`。`UpdateState.busy` 时页面每 3 秒查一次进度。
- 安装期间车不能用：页面先说明后果，再验证身份，没有凭据 `install` 会拒绝。自动升级打开后不再逐个询问，所以打开时也要确认。服务端仍要检查挡位、电量、车内是否有人。不给助手开放安装，只能打开页面。

### 哨兵事件 `sentryRepository`
- `events(vin, cursor, size) / event(vin, id) / delete(vin, id)`，需要 `SharePermission.RECORDS`；打开详情就算已读。
- 推送和消息直接链到 `carai://sentry_event?id=xx`。事件类型在 `SentryEventType`，不认识的显示成「周围有异常」。
- 画面里可能有路人：不缓存到本机，录像地址由服务端给有时效的 https 链接。

### 消息与通知设置
| 接口 | 说明 |
|---|---|
| `messages.unread: StateFlow<Map<MessageType, Int>>` | 未读数的唯一来源；设为「只进消息中心」的类型不计 |
| `messages.page(category, cursor, size)` / `markRead` / `markAllRead` / `delete` | 列表接 `Paginator` |
| `messages.receive(message)` | 长连接收到消息时调用：按设置弹通知、只进列表或丢弃，并发 `MessageReceived` 事件 |
| `messages.explain(message): DeliveryReason` | 按现在的设置会怎么处理、为什么；「调试面板 → 通知联调」可以模拟收到各类消息 |
| `notificationSettings.prefs: StateFlow<NotificationPrefs>` | 总开关、每类的接收方式、免打扰时段（每天 / 周一到周五 / 周末，`quietHours.days`；跨夜按开始那天算，服务端推送也要按同样的规则）、临时静音、屏蔽名单、是否显示内容 |
| `setMode(types, mode)` / `block(sender)` / `unblock(id)` / `muteFor(ms)` / `update { }` | 立即生效并存本机，经离线队列同步到账号；断网也能改 |

- **新消息类型**：在 `MessageType` 加一项（标题、分类、关键词），消息中心、通知设置、助手自动支持。涉及安全的设 `locked = true`，用户不能关闭，免打扰时也提醒。
- **服务端必须用同一套规则过滤推送**：App 在后台或被杀掉时，推送由系统直接展示，客户端拦不住。`NotificationPrefs.decide` 是规则的参考实现。
- 长连接消息格式：`{"type":"message","data":AppMessage}`。

### Repository
列表统一返回 `AppResult<Page<T>>`（接口结构 `PageDto{items,nextCursor}`），直接接 `Paginator`。
点赞成功后发 `PostChanged` 事件，列表与详情互相同步。
服务宫格、Banner 由接口下发 `link`（`carai://…`），增减入口不用发版，校验由目标页的 `RouteMeta.requires` 决定。

## Mock 接口
`domain/api/mock/*Mock.kt`，数据在内存里（点赞、绑车、控车会真实改变状态，重启恢复）；需要登录的接口没有 token 时返回 401。接口路径是自拟的，后端就绪后按实际协议调整 `RemoteXxxRepository`。

### 接口清单
字段以同名 Mock 文件和 `@Serializable` 模型为准，统一包在 `{code, message, data}` 里。

| Mock 文件 | 接口 |
|---|---|
| `AuthMock` | `POST /auth/sms-code`、`POST /auth/login`、`POST /auth/refresh`、`GET /user/profile` |
| `AppMock` | `GET /app/config`、`POST /push/bind`、`POST /client/crashes` |
| 车辆 | `GET·POST /vehicles`、`PUT /vehicles/{vin}`（`name` / `plate`，只传要改的）、`DELETE /vehicles/{vin}`、`GET /vehicles/{vin}/status`、`POST /vehicles/{vin}/commands`、`GET·PUT /vehicles/{vin}/charge-settings`（充电上限、预约时段）、`GET /vehicles/{vin}/commands`（控车记录，分页；含其他手机和助手下发的，`operator` 由服务端给出）、`GET /vehicles/{vin}/commands/{id}` |
| 消息 | `GET /messages?category&cursor&size`、`GET /messages/unread`（两者都要按通知偏好过滤：屏蔽的发送者、不接收的类型不返回也不计数）、`POST /messages/read`、`DELETE /messages/{id}`、`GET·PUT /notification/prefs` |
| 反馈 / 上传 | `GET·POST /feedback`、`POST /files`（带 `Idempotency-Key` 时重传只存一份；multipart：`file`、`scene`，`scene` 见 `UploadScene`，网页上传的是 `web`） |
| 网页登录 | `POST /auth/web-ticket`，要求见 [web](web.md) |
| 社区 | `GET·POST /posts`（发帖带 `Idempotency-Key`，重复的返回第一次的结果）、`GET /topics/posts?name`（话题下的帖子，新的在前）、`GET /posts/{id}`、`GET·POST /posts/{id}/comments`（`replyToId` 回复某条，返回带 `replyTo`）、`DELETE /posts/{id}/comments/{commentId}`、`PUT /posts/{id}/like` |
| 注销账号 | `POST /user/deletion`，请求头带 [敏感操作凭证](verify.md)（操作 `delete_account`）。有没处理完的订单等不能注销时返回业务错误，`message` 直接给用户看。成功后 `DeleteAccountUseCase` 清掉本机上这个账号的数据。**新增按账号存在本机的数据时放 `core.accounts.current`**，就会一起清掉，见 [storage](storage.md#属于账号还是属于手机)。等结果时已经换了别的账号：只清旧账号的，新账号的登录、搜索历史和手机号不动 |
| 个人资料 | `PUT /user/profile`（`nickname` / `avatar`，只传要改的），返回改完的资料；头像先走 `/files`，`scene=avatar` |
| 积分 | `GET /user/points`（变动明细，新的在前，正数获得、负数使用）；余额在 `GET /user/assets`；签到 `GET /user/check-in`（`{streak, checkedToday, rewards}`，规则和「今天」都由服务端定）、`POST /user/check-in`（返回签完的进度，重复签返回业务错误） |
| 作者与治理 | `GET /authors/{id}`、`GET /authors/{id}/posts`、`PUT /authors/{id}/follow`、`GET /user/following`、`POST /reports`；屏蔽名单在通知设置里（`/notification/prefs` 的 `blockedSenders`），**信息流、搜索、评论接口也要按它过滤** |
| 我的帖子 | `GET /user/posts`、`GET /user/favorites`、`PUT /posts/{id}/favorite`、`DELETE /posts/{id}`；`Post.mine` 由服务端判断 |
| 搜索 | `GET /search/posts?q`、`GET /search/products?q` |
| 收货地址 | `GET / POST /user/addresses`、`PUT / DELETE /user/addresses/{id}`；默认地址由服务端保证唯一，列表里排第一 |
| 权益 | `GET /user/coupons?status`、`GET /user/medals` |
| 行车报告 | `GET /vehicles/{vin}/driving-report?period=week\|month` |
| 订单 | `POST /orders`（`requestId` 去重，金额由服务端算）、`GET /orders/coupons?productId&count`（本单可用的券和减免金额，减得最多的在前）、`GET /orders?status`、`GET /orders/{id}`、`POST /orders/{id}/cancel`、`POST /orders/{id}/confirm`（确认收货）、`GET /orders/{id}/shipping`（动态新的在前）、`POST /orders/{id}/review`（每单一次，完成后才能评价，返回带 `reviewed` 的订单；`anonymous` 时服务端不得下发真实用户）；下单带 `couponId` 占用券，取消订单退回；支付未接入 |
| 购物车 | `GET /cart`、`POST /cart/items`（同商品同规格加数量）、`PUT /cart/items/{id}`（改数量）、`DELETE /cart/items?ids`，都返回改完后的整个购物车，标题、图片、价格现查，下架的带 `available: false`；`GET /cart/coupons?ids`；`POST /cart/checkout`（`requestId` 去重，每种商品生成一个订单，全部成功或全部失败，一张券只用在减得最多的那件上，成功后移出购物车，返回订单列表） |
| 商城 | `GET /mall/home`、`GET /products`、`GET /products/{id}`（带 `reviewCount`、`rating`，登录后带 `favorited`）、`GET /products/{id}/reviews`、`PUT /products/{id}/favorite`、`GET /user/favorite-products` |
| 服务 | `GET /service/home`（`floor` 是运营楼层，见 [ops-card](../guide/ops-card.md)）、`GET /charging-stations`、`GET /stores`（带 `latitude` / `longitude` 才能导航）、`GET /places?keyword=&lat=&lng=`（地点搜索与地址解析）、`POST /bookings`、`GET /bookings`（新的在前；`status` 直接显示，能否改期、取消看 `cancellable`）、`POST /bookings/{id}/cancel`、`PUT /bookings/{id}`（`{date}` 改期，状态回到待确认） |
| 用户 | `GET /user/assets` |
| 长连接（没有 Mock） | `/realtime`，见 [socket](socket.md) |

`GET /app/echo` 只给工具箱的网络演示用。

## 测试
`CarAppTest`、`AppGraphTest`、`MessageTest`（消息、通知设置、反馈、发帖）。
