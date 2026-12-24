# 业务模块 `domain.*`

## 职责
五个 Tab 的业务模型、接口与全局状态。纯 Kotlin，Kuikly 页面与原生页面共用；页面在 `shared-ui-kuikly` 的同名目录。

## 入口（页面里 `graph.xxx`）
| 业务 | 入口 | 包 |
|---|---|---|
| 协议 | `agreements: AgreementManager` | `domain.agreement` |
| 车辆 | `vehicles: VehicleManager` | `domain.vehicle` |
| 社区 | `communityRepository`、`toggleLike(post)` | `domain.community` |
| 商城 | `mallRepository` | `domain.mall` |
| 服务 | `serviceRepository`、`createBooking(...)` | `domain.service` |
| 用户资产 | `userRepository` | `domain.user` |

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
| `status: StateFlow<VehicleStatus?>` | 当前车车况，先缓存后网络 |
| `running: StateFlow<Set<ControlCommand>>` | 执行中的指令，用于按钮 loading |
| `refresh()` / `refreshStatus()` / `select(vin)` / `bind(vin)` / `unbind(vin)` | 切换账号时状态与缓存自动清空，旧请求的结果会被丢弃 |
| `control(command, temperature?)` | 下发 → 每秒查询结果（最长 30 秒）→ 刷新车况；同一指令不可重复下发 |

新增控车按钮：`ControlCommand` 加指令，`ui/car/VehicleControls.kt` 加一条 `ControlSpec`。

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
| 车辆 | `GET·POST /vehicles`、`DELETE /vehicles/{vin}`、`GET /vehicles/{vin}/status`、`POST /vehicles/{vin}/commands`、`GET /vehicles/{vin}/commands/{id}` |
| 社区 | `GET /posts`、`GET /posts/{id}`、`GET /posts/{id}/comments`、`PUT /posts/{id}/like` |
| 商城 | `GET /mall/home`、`GET /products`、`GET /products/{id}` |
| 服务 | `GET /service/home`、`GET /charging-stations`、`GET /stores`、`POST /bookings` |
| 用户 | `GET /user/assets` |
| 长连接（没有 Mock） | `/realtime`，见 [socket](socket.md) |

`GET /app/echo` 只给工具箱的网络演示用。

## 测试
`CarAppTest`、`AppGraphTest`。
