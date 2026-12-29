# app-future 架构审查与修复清单

审查日期 2026-12-27 · 分支 `master` · [基线 95eba6c](https://github.com/kirin233x/app-future/commit/95eba6c17a65db34620fd41590fd17d084a269f8)

本次抽查覆盖 KMP 共享层、Kuikly 页面与宿主入口。建议保留现有五个共享模块、手写 DI、SPI 和业务 Contract。优先解决异步操作的身份归属问题，再根据实测决定启动优化和模块拆分。

P0 建议在接入真实生产业务前完成，P1 纳入近期迭代，P2 按团队规模和构建数据决定。以下时序来自静态代码分析，尚未在真机复现。复选框用于跟踪修复，建议在回归测试通过后勾选并附提交号。

| 完成 | 编号 | 修复目标 | 提交 |
| --- | --- | --- | --- |
| [x] | P0-1 | 旧请求不能借用新会话，也不能写回新账号 | 571b5f7、5db6f88 |
| [x] | P0-2 | 所有控车入口执行相同的授权策略 | 132f10e，服务端鉴权待后端 |
| [x] | P0-3 | 安全存储失败时不向普通 KV 写入凭证 | 571b5f7 |
| [x] | P1-1 | 指令按会话、车辆和命令原子去重 | 571b5f7、5db6f88 |
| [x] | P1-2 | 收敛 AppGraph 的运行时职责 | 8d9c7cf |
| [ ] | P1-3 | 避免后台启动提前构造助手所依赖的业务对象 | a2a9835，真机耗时未测 |
| [x] | P2-1 | 验证业务模块边界，按需引入编译期隔离 | 未改代码，只做了核对 |

## P0-1　请求与状态缺少统一的会话边界

**证据**　[AuthInterceptor.kt L36–52](https://github.com/kirin233x/app-future/blob/95eba6c17a65db34620fd41590fd17d084a269f8/shared-domain/src/commonMain/kotlin/com/carai/app/domain/auth/AuthInterceptor.kt#L36-L52) 以 Token 变化判断刷新成功，[AuthInterceptor.kt L69–100](https://github.com/kirin233x/app-future/blob/95eba6c17a65db34620fd41590fd17d084a269f8/shared-domain/src/commonMain/kotlin/com/carai/app/domain/auth/AuthInterceptor.kt#L69-L100) 随后读取当前会话并重试。[SessionManager.kt L91–105](https://github.com/kirin233x/app-future/blob/95eba6c17a65db34620fd41590fd17d084a269f8/shared-domain/src/commonMain/kotlin/com/carai/app/domain/session/SessionManager.kt#L91-L105) 对实际刷新结果已有账号校验，但无法覆盖跳过刷新的分支。

例如 A 的请求发出后，用户退出并登录 B。若 A 的请求此时返回 401 且仍满足刷新条件，B 的不同 Token 可能被当成 A 刷新后的 Token，导致旧请求以 B 的身份重发。

[VehicleManager.kt L55–132](https://github.com/kirin233x/app-future/blob/95eba6c17a65db34620fd41590fd17d084a269f8/shared-domain/src/commonMain/kotlin/com/carai/app/domain/vehicle/VehicleManager.kt#L55-L132) 中 `refresh` 和 `update` 有账号判断，`bind`、`unbind` 和 `control` 的结果处理缺少同等保护。[VehicleManager.kt L155–160](https://github.com/kirin233x/app-future/blob/95eba6c17a65db34620fd41590fd17d084a269f8/shared-domain/src/commonMain/kotlin/com/carai/app/domain/vehicle/VehicleManager.kt#L155-L160) 先写车况缓存，再核对当前 VIN。退出时清空状态无法阻止旧请求稍后写回。

**建议**　每次登录创建独立会话标识，令牌续期保持标识不变。请求、刷新合并、重试和状态提交都绑定发起会话。登录、退出和换环境时统一使旧会话失效。账号级作用域管理用户任务，车辆级作用域管理随切车失效的查询和订阅。已下发指令单独追踪，取消客户端协程不代表服务端撤销。

**处理结果**　属实，已修。每次登录有唯一的 `Session.loginId`，续期和改资料不变，重新登录就变（同一账号也算）。旧请求不再换用新令牌重发，也不会让新登录退出；`VehicleManager` 的所有写回都先核对是不是同一次登录，旧指令后续的查询也不再发出。顺带修了同类问题：旧账号的「消息已读」晚到会减少新账号的未读数。没有另建「账号级 / 车辆级作用域」：旧任务不取消，只是结果作废，改动更小。测试 `SessionSwitchTest`、`AccountSwitchTest`。

**回归验收**

- [x] 用可挂起的 Fake 固定时序，A 发请求 → 登录 B → A 返回 401。断言没有以 B 身份发出的重试，B 保持登录。
- [x] 同一账号退出再登录，旧请求也不能写回。正常续期仍可合并并发刷新并重试一次。
- [x] 让旧绑定、解绑、控车响应晚于账号切换返回，检查新车库、当前 VIN、车况缓存和运行中指令均未被改写。

## P0-2　控车验证依赖调用入口

**证据**　[VehicleControls.kt L132–153](https://github.com/kirin233x/app-future/blob/95eba6c17a65db34620fd41590fd17d084a269f8/shared-ui-kuikly/src/commonMain/kotlin/com/carai/app/ui/car/VehicleControls.kt#L132-L153) 在页面执行确认与生物识别。[VehicleSkill.kt L77–85](https://github.com/kirin233x/app-future/blob/95eba6c17a65db34620fd41590fd17d084a269f8/shared-domain/src/commonMain/kotlin/com/carai/app/domain/vehicle/VehicleSkill.kt#L77-L85) 通过助手风险等级进入控车流程。[VehicleManager.kt L76–95](https://github.com/kirin233x/app-future/blob/95eba6c17a65db34620fd41590fd17d084a269f8/shared-domain/src/commonMain/kotlin/com/carai/app/domain/vehicle/VehicleManager.kt#L76-L95) 检查权限、车辆能力和重复指令，但调用参数没有绑定确认时的 VIN 和验证结果。这里未验证服务端授权行为。

**建议**　统一由 Domain 的控车服务决定风险和验证要求，页面与助手负责展示交互。确认前固定会话、VIN、指令和参数，提交前重新检查上下文。评估复用 [SensitiveVerifier.kt L1–45](https://github.com/kirin233x/app-future/blob/95eba6c17a65db34620fd41590fd17d084a269f8/shared-domain/src/commonMain/kotlin/com/carai/app/domain/verify/SensitiveVerifier.kt#L1-L45)，服务端负责最终鉴权和凭证校验。

**处理结果**　属实，已修。`VehicleManager.order` 先固定登录、车辆、指令和参数，`control` 对高风险指令强制检查 `Approval`（只对这一条有效，1 分钟过期）。页面、助手、用车场景共用一套，场景原来也有同样的问题。之后「车辆系统升级」和「用车授权」也改成了同一套。测试 `ControlApprovalTest`。

`SensitiveVerifier` 已评估，这次没接：它要服务端发放并核对一次性凭证，控车接口还没有这个约定。**现在的凭据只证明手机这边是本人，服务端仍要自己鉴权**，接法写在 [verify.md](../modules/verify.md)。

- [x] 页面和助手对同一高风险指令执行相同策略。取消、验证失败或凭证过期时均不下发。
- [x] 确认期间切车、切账号或修改参数，旧确认失效。验证 Fake 收到的 VIN 与用户确认的目标一致。

## P0-3　安全存储失败后回退到普通 KV

**证据**　[SessionManager.kt L14–45](https://github.com/kirin233x/app-future/blob/95eba6c17a65db34620fd41590fd17d084a269f8/shared-domain/src/commonMain/kotlin/com/carai/app/domain/session/SessionManager.kt#L14-L45) 在安全存储写入失败后调用 `kv.putObject(KEY, session)`，与 [开发规范第 0 节](../../CLAUDE.md) 的令牌存储约束冲突。读取时优先使用安全存储，还应考虑旧值删除失败的情况。

**建议**　写入失败时仅保留内存会话，明确告知用户下次可能需要重新登录。区分安全存储不可用、无记录、记录损坏。为旧 KV 迁移和退出清理定义失败处理，避免恢复失效会话。

**处理结果**　属实，已修。写不进安全存储时登录只留在内存，「我的」页提示下次要重新登录；旧版明文登录态搬不进去也删除；连删除都失败时靠「已作废」标记，重启不恢复。记录损坏会记一条不含原文的日志。读取时「不可用」和「没有记录」没有区分：处理都是重新登录，要区分得改三端原生协议，不值得。测试 `SessionSecurityTest`。

- [x] 模拟写入失败，普通 KV 中没有新增令牌。重启后不会恢复已退出或被替换的旧会话。
- [x] 覆盖历史 KV 迁移成功、迁移失败、删除失败和重启恢复，日志中无凭证。

## P1-1　共享状态的复合操作缺少原子性

**证据**　[VehicleManager.kt L37–51](https://github.com/kirin233x/app-future/blob/95eba6c17a65db34620fd41590fd17d084a269f8/shared-domain/src/commonMain/kotlin/com/carai/app/domain/vehicle/VehicleManager.kt#L37-L51) 与 [VehicleManager.kt L80–95](https://github.com/kirin233x/app-future/blob/95eba6c17a65db34620fd41590fd17d084a269f8/shared-domain/src/commonMain/kotlin/com/carai/app/domain/vehicle/VehicleManager.kt#L80-L95) 用命令集合表示运行状态。检查、加入、移除分步完成。两个线程可能同时通过检查。只按命令去重还会让 A 车的操作占用 B 车的同类按钮。[SessionManager.kt L83–120](https://github.com/kirin233x/app-future/blob/95eba6c17a65db34620fd41590fd17d084a269f8/shared-domain/src/commonMain/kotlin/com/carai/app/domain/session/SessionManager.kt#L83-L120) 的持久化、状态更新和通知也需要明确写入顺序。

**建议**　用会话标识、VIN、命令组成去重键，以原子更新或短临界区完成占用。释放时核对本次执行 ID，防止旧任务的 finally 清除新任务。网络和轮询放在临界区外。会话变更采用统一的串行写入策略。

**处理结果**　属实，已修。占用改为一次原子更新，按车辆 + 指令去重；重新登录时占用列表清空，所以键里不用再带会话。释放只移除自己那一次。会话的读改写全部用原子更新，写完发现又变了就再存一次。测试里用 200 个并发调用和 300 轮并发续期 / 退出 / 登录验证（桌面 JVM）。

- [x] 两个入口并发提交同车同命令，只下发一次。不同车辆互不阻塞。
- [x] 旧任务结束、失败或取消后，只释放自己的占用。并发续期和退出后，内存与持久化结果一致。

## P1-2　AppGraph 同时承担依赖组装和运行策略

**证据**　[AppGraph.kt L133–176](https://github.com/kirin233x/app-future/blob/95eba6c17a65db34620fd41590fd17d084a269f8/shared-domain/src/commonMain/kotlin/com/carai/app/domain/AppGraph.kt#L133-L176) 管理环境清理与网络链，[AppGraph.kt L242–277](https://github.com/kirin233x/app-future/blob/95eba6c17a65db34620fd41590fd17d084a269f8/shared-domain/src/commonMain/kotlin/com/carai/app/domain/AppGraph.kt#L242-L277) 组装助手和网页能力，[AppGraph.kt L291–354](https://github.com/kirin233x/app-future/blob/95eba6c17a65db34620fd41590fd17d084a269f8/shared-domain/src/commonMain/kotlin/com/carai/app/domain/AppGraph.kt#L291-L354) 处理账号监听、隐私授权、埋点与请求头。多类无关需求都会修改同一入口。

**建议**　优先随 P0-1 提取会话生命周期，再按实际改动频率拆出隐私授权、网络、助手和网页组装逻辑。保留手写 DI 和现有业务 Graph，避免只为降低行数增加转发层。

**处理结果**　部分采纳。埋点、崩溃上报和隐私授权有自己的状态和规则，拆成 `Telemetry`。网络链、助手、网页那几段只是把对象拼起来，拆出去只会多转一道手，按「避免转发层」的建议先不动。会话的规则都已经在 `SessionManager` 里，也没有再包一层。测试 `TelemetryTest`、`AppGraphTest`。

- [x] 重复初始化不重复注册监听。切环境仍清理会话、缓存和离线任务。
- [x] 同意、撤回和再次授权后，埋点、崩溃上报与设备标识的行为符合原有约束。

## P1-3　启动原因生效前已触发部分业务初始化

**证据**　[AppRuntime.kt L69–105](https://github.com/kirin233x/app-future/blob/95eba6c17a65db34620fd41590fd17d084a269f8/shared-ui-kuikly/src/commonMain/kotlin/com/carai/app/ui/runtime/AppRuntime.kt#L69-L105) 在安装时访问 `App.graph.assistant`，[AppGraph.kt L230–251](https://github.com/kirin233x/app-future/blob/95eba6c17a65db34620fd41590fd17d084a269f8/shared-domain/src/commonMain/kotlin/com/carai/app/domain/AppGraph.kt#L230-L251) 遍历六个模块的 skills。以 [CarGraph.kt L31–65](https://github.com/kirin233x/app-future/blob/95eba6c17a65db34620fd41590fd17d084a269f8/shared-domain/src/commonMain/kotlin/com/carai/app/domain/vehicle/CarGraph.kt#L31-L65) 为例，构造技能会访问车辆管理器和多个 Repository。该调用链证明部分对象提前构造，实际耗时和网络活动尚未测量。

**建议**　先记录正常、推送、小组件和蓝牙拉起时的构造次数与耗时。按需延迟助手注册，或将技能描述与执行对象工厂分开。同步检查路由、离线处理器及启动任务注册是否仍触发相同依赖。

**处理结果**　属实，已修。改造前每次拉起进程都会创建全部模块的助手技能（61 个功能）；现在第一次用到助手时才创建，路由规则也不再提前创建爱车模块。启动任务本来就是用到才创建。离线处理器仍会创建社区和消息两个 Repository，只是两个小对象，没有改。

桌面 JVM 上这一步第一次约 55 毫秒（含加载类），之后约 0.8 毫秒，现在从启动挪到了首次打开助手。**真机上的冷启动和首次打开助手耗时没有测**，所以第一条不勾。测试 `AppStartupTest`。

- [ ] 后台拉起仅构造对应场景必需的对象。对比改造前后冷启动和首次打开助手耗时。
- [x] 首次使用助手时技能齐全、优先级不变，多次进入不重复注册。

## P2-1　业务模块边界主要由脚本约束

**证据**　业务逻辑共用 [shared-domain](../../shared-domain/build.gradle.kts)，业务页面共用 [shared-ui-kuikly](../../shared-ui-kuikly/build.gradle.kts)。[模块检查](../../tools/check/modules.py) 配合 Contract 限制跨业务访问，同一 Gradle 模块内的公开实现仍可被编译器直接引用。

**建议**　暂时保留现有模块。先跟踪跨业务改动频率、增量编译时间和团队归属。若出现独立交付需求，选一个业务试拆，验证两套 Kotlin 工具链的维护成本。

**处理结果**　同意先不拆。以「精选」（mall / order / benefit）核对：移除它只需要改自己的目录、它的 Mock 接口，以及组装的地方（`AppGraph`、`Pages`、`AppRoutes`、`ModuleAssembly`、`MainPage`、`SearchPage`、助手页面表），不用改别的业务。业务间直接引用由 `rules.py` 拦截，当前通过。没有试拆，所以没有构建耗时数据。

- [x] 模拟移除一个业务，核对除自身目录和组装入口外还有哪些业务必须修改。
- [x] 确认业务间通过 Contract、路由、事件或 UI 插槽合作。若试拆，记录构建耗时与三端验证结果。

## 验证记录

| 项目 | 本次结果 |
| --- | --- |
| `python3 tools/check/rules.py` | 通过 |
| `python3 tools/check/arch.py --all` | 已完成。提示 ChannelServices.kt 520 行、LoginPage.kt 有 6 个状态、两个模块存在同名 record。仅作排查线索 |
| `bash scripts/verify.sh` | 下载 Gradle 8.11.1 时网络不可达，未进入 JVM 测试、Android 打包和鸿蒙 Kotlin 编译 |
| iOS、鸿蒙打包、真机与性能基线 | 未验证 |

建议先用可控的异步返回顺序补回归测试，再修复对应代码。勾选的验收项已由单测覆盖（P2-1 是代码核对），说明见各节「处理结果」；真机均未验证。
