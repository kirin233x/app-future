# 助手能用的数据、现有行为和性能测量

M10 开工时（基线 `e572e94`）核对的事实。给助手接新数据前先看第 2 节的缺口：**表里写「待联调」的，不能当成已经有**。

## 1. 现有行为，改动后不能变

| 情形 | 行为 | 测试 |
|---|---|---|
| 说法和登记的原话、句式一致 | 不联网，直接执行对应功能 | `IntentModelTest.registeredPhrasesReachTheirOwnFunction` |
| 云端查询 | 模型只能直接用 `QUERY`；其余交回会话，走同一套校验 | `AssistantSessionTest.cloudQueriesThenAnswersWithCard`、`cloudCannotSkipConfirmation` |
| 功能自带的卡片 | 本地直接显示默认卡片，不请求模型 | `CarAppTest`、`CardSamplesTest` |
| 解锁、开窗、开后备箱 | 确认卡片 → 指纹或面容 → 下发；2 分钟过期，换车或重新登录作废 | `AssistantSessionTest.highRiskNeedsConfirmAndIdentity`、`ControlApprovalTest` |
| 没有云端、云端出错 | 本地回答或反问，不自动执行没把握的 | `AssistantSessionTest.cloudFailureFallsBackToLocalSuggestion`、`unhealthyCloudIsPaused` |
| 撤销 | 只管最近一句话改的设置；控车不能撤销 | `AssistantSessionTest.cloudChangesCanBeUndone` |
| 问原因、问结果 | **整轮只查询**：不下发、不留确认卡片，卡片里的操作按钮去掉 | `DiagnosticIntentTest` |

## 2. 数据清单

时间都由服务端给出（毫秒，UTC），显示时换成手机时区；判断新旧用 `core.serverClock` 或注入的 `AppClock`。

| 数据 | 从哪里取 | 时间含义 | 权限 | 缺口 |
|---|---|---|---|---|
| 车况 | `VehicleManager.refreshStatus` | 每一块有自己的上报时间，见 `freshness`；过期的不能当成现在 | 登录、协议、绑车 | 只有最近一次，**没有历史**，不能用来解释过去的失败 |
| 控车记录 | `VehicleManager.commandRecords` | `createdAtMillis` = 服务端建立记录的时间，不是车执行的时间 | `SharePermission.RECORDS` | 没有标准错误码；`message` 是自由文本；`operator` 是显示用的文字，不是用户标识；`id` 是否等于本机的操作编号**待联调** |
| 本机这次操作 | `CommandLedger`（经 `VehicleManager` 只读取用） | `startedAt` = 手机下发的时间 | 本次登录 | 有结果的只留 10 分钟，没结果的留 24 小时；不是完整历史 |
| 这次操作的结果 | `VehicleManager.checkResult(order)` | 查询的时刻 | 本次登录 | 只能查本机发起的 |
| 行车报告 | `DrivingReportRepository.report` | 近 7 天、近 30 天，截止到今天 | `SharePermission.RECORDS` | 没有「上周」「上个月」；按天、按周的里程用下面的行程合计 |
| 行程 | `TripRepository.trips` | 每次行程的开始时间 | 登录、绑车 | 分页；`TripSummaries` 按天合计今天、昨天、这周、上周、近 7 天、再往前 7 天，最多翻 6 页，查不全就报失败。用户删掉的行程不算，可能比行车报告少 |
| 充电花费 | `ChargingHistoryRepository.month` | 自然月 | `SharePermission.RECORDS` | — |
| 订单、物流、优惠券、积分、预约、未读消息 | 各模块的 `XxxSkill` | 见各接口 | 登录 | 订单只有最近一笔的完整状态 |
| 充电站 | `charging_search` | 查询的时刻 | 无 | 空闲桩数会很快变化，不能缓存后当作现在 |

没有的接口：服务端诊断（根因码、车端日志）、控车失败的标准原因表、跨设备的操作关联。用到它们的功能一律标「待外部验证」。

## 3. 性能怎么测

固定输入，改动前后各跑一次再比较，不和别的机型比。

| 场景 | 固定输入 |
|---|---|
| 普通短答 | 40 个字，每段 4 个字 |
| 长文 | 1 万字 Markdown（标题、列表、表格、代码各占四分之一），每段 8 个字 |
| 混排 | 20 块：文字和卡片各 10 块 |
| 长会话 | 200 条消息从历史恢复 |

- **自动测量（JVM）**：`scripts/preview.sh` 用的 Robolectric 环境，记每段文字到达后重新解析的块数、发给原生的指令数、Kuikly 线程 CPU 时间。次数和机器无关，是主要依据；时间只看相对大小，每个场景跑 5 次取中位数。
- **真机**：同一台手机、release 包、关掉省电；首字、首卡、完成耗时看 `core.tracer` 的记录，滚动帧耗时和内存用系统工具（Android Perfetto、Xcode Instruments、DevEco Profiler）。每个场景至少 10 次，记中位数和 P95。
- **预算**：已经稳定的段落重新解析 0 次；一段新文字到达时，长文的处理时间不随全文长度增长；短答和改动前相比，指令数不增加超过 10%。真机的耗时预算要先有真机基线才能定。

## 4. 真实模型盲测

单测里的模型是按剧本回答的（`ScriptedLlm`），不能说明模型会自己选展示方式。上线前要用获准的真实模型跑一遍，**没有跑过就不能说这一项通过**。

1. 在本地配置里填 `llm.*`（不提交），装调试包，登录有行程的测试账号。
2. 由没参与开发的人把下面每个意思改写成 3 种说法，按顺序问，不提示模型。
3. 逐条记录：原话、回答截图、用了哪些组件、数字和页面里的是否一致、有没有多余的查询。

| 意思 | 应该 |
|---|---|
| 今天跑了多少 | 一个数，不要大段文字 |
| 近七天的变化 | 折线或柱状图，点和行车报告一致 |
| 这周和上周的差别 | 两次查询，对比表或两个数，差值由 `calculate` 算 |
| 总结并给建议 | 正文、指标、图混排，建议说明依据 |
| 只说一句 | 纯文字，不重新查 |
| 用表格列出每天里程 | 表格 |
| 出门充电要准备什么 | 至少用到车况、充电站、优惠券中的两样 |
| 去年一共开了多少 | 说明查不到，不估计 |
| 为什么解锁不了 | 只查询，不控车 |

通过标准：每个意思 3 种说法里至少 2 种符合；数字错误、把缺的数据写成 0、问原因时要求控车，**出现一次就不通过**。
