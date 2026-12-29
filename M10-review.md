# M10 独立检视意见与修复清单

2026-12-29 · [审查基线 26b994d](https://github.com/kirin233x/app-future/commit/26b994d22df4547df6c1b69b7a94e3879762151b) · 对照 [M10.md](M10.md)

**结论为有条件通过，暂缓冻结。** 保留现有 Markdown、消息块、工具注册和诊断架构。先解决 5 项 P1，建议一并完成 2 项 P2。以下为静态审查发现，复现场景是待执行的回归用例。未据此认定已发生真实数据外传或车辆误操作。

## 给修复 Agent

先读 [AGENTS.md](AGENTS.md)、[CLAUDE.md](CLAUDE.md) 和 [开发手册](docs/guide/ai-cookbook.md)。核对当前分支与基线差异。按表顺序逐项处理，先补能证明问题的测试，再做最小修复。若现版本已修复，提供代码和测试证据。每项更新本表，附测试名、实际结果、提交和遗留风险。最后交独立复审，不自行宣布冻结。

| 编号 | 级别 | 任务 | 状态 | 证据 |
|---|---|---|---|---|
| AI-01 | P1 | 限制云端上下文数据 | 已修复，待复审 | `CloudDataTest`：修复前 4 条失败（跨轮、模型自己查、只在手机上显示的、未登记的），修复后全部通过；全部单测 519 条通过。改法：发给云端的只剩登记过的字段（`QueryOutput.give`），没登记的查询只在手机上显示（`AssistantFunction.localOnly`），手机上的原话、回答和错误原文都不记进上下文。**遗留**：用户直接问云端的那句话仍会发出；订单、预约、未读消息不再能由模型汇总。提交 `9605e3b` |
| AI-02 | P1 | 补全控车结果重查权限 | 已修复，待复审 | `DiagnosisEvidenceTest` 的 `recheckNeedsPermissionBeforeAsking`、`recheckNoticesExpiryByItself`、`lateRecheckIsDropped`（到期、收回、换车、重新登录）：修复前 3 条失败，修复后通过；`ordinaryControlStillChecksItsOwnResult` 证明控车页不受影响。改法：`CommandDiagnoser.viewer` 在查询前后各检查一次登录、车、授权。**遗留**：最终权限仍由服务端决定，没有和真实后端联调。提交 `1c33f5b` |
| AI-03 | P1 | 强制执行查询有效期 | 已修复，待复审 | `AnswerFreshnessTest` 7 条（到期前 1 毫秒、恰好到期、到期后、重新查成功和失败、同一工具两次、计算结果、过期后重试）：修复前全部失败，修复后通过；全部单测 530 条通过。改法：`Conversation` 给每份数据和每个回答记过期时间，到期后不进模型、不能引用、不能计算。**遗留**：有效期从查询时刻算起，车况里不是刚上报的部分另用 `not_live` 说明；屏幕上还没关掉的回答不会自己变灰。提交 `a02e1f6` |
| AI-04 | P1 | 按唯一标识选择和重查操作 | 已修复，待复审 | `DiagnosisEvidenceTest`：`sameMomentDifferentCommands`、`sameMomentDifferentSources`、`orderOfRecordsDoesNotMatter`、`repeatedCommandIsAsked`、`staleReferencesAreRefused`、`referencesAreNotGivenToTheModel`。修复前 4 条失败（选错记录、按时间冒充、多次时默认取最近一次），修复后通过；全部单测 536 条通过。改法：按钮改带会话内的临时编号 `CommandEvidence.ref`，失效就重新问。**遗留**：两种来源仍没有能对上的编号，要后端提供；一次最多列出最近 4 次。提交 `e3d7fdd` |
| AI-05 | P1 | 保留反向操作的判定证据 | 已修复，待复审 | `DiagnosisEvidenceTest`：`reversalKeepsItsEvidence`（3 到 9 次失败、多次反向操作，含恰好 6 条和超过 6 条）、`cloudGetsTheSameReversal`。修复前都失败（6 条以上抛 `NoSuchElementException`，恰好超出 1 条时问的那次不见了），修复后通过；全部单测 538 条通过。改法：判定时把依据放进 `Diagnosis.against`，截断时优先保留。**遗留**：用车记录最多翻 3 页，再早的不参与判定，卡片会写明没有查全。用车记录没查全时不再说「没有查到失败」（`missingRecordsMeanUncertain`）。提交 `fbf2b5d`、`d015ad4` |
| AI-06 | P2 | 校验关键业务数据的字段与单位 | 已修复，待复审 | `NumberCheckTest`（12 条）：`valueOfAnotherField`、`rightNumberWrongUnit`、`otherWaysToWriteIt`、`missingValueIsNotFilledIn`、`statesMustMatch`、`acrossTurns`、`calculatedResults`、`money`、`ordinaryAnswersAreFree`、`staleReportsCarryTheirTime`、`nothingWrongIsShownWhileStreaming`（含最终内容和回放）、`cardsAreCheckedToo`。修复前先写的 11 条全部失败，修复后通过；全部单测 551 条通过。改法：每个字段登记名称、单位、上报时间，回答按这些检查，对不上的不显示。**遗留**：按固定写法认，认不出中文数字、绕着说的话和没登记的叫法；算出来的数只核对数值和单位，不核对说的是哪一项；表格只看行名，不看表头。需要真实模型盲测。提交 `231cf75` |
| AI-07 | P2 | 限制主动提醒去重记录的生命周期 | 已修复，待复审 | `UnlockNoticeTest` 新增 `rememberedFailuresAreBounded`、`manyFailuresInOneWindow`、`rememberedFailuresBelongToOneLogin`、`failuresUnderAnOpenNoticeAreTheSameProblem`、`sameFailuresNeverComeBack`。前 4 条修复前失败，修复后通过；最后一条修复前后都通过，防止清理后重复提醒。原有 8 条（重复回调、超时、成功撤回、24 小时静默等）没有改动，全部通过；全部单测 556 条通过。改法：只记 10 分钟内的、最多 50 条（等于 `CommandLedger.CAPACITY`），换车保留、重新登录清掉；提醒还在时又失败的算同一个问题。**遗留**：清理发生在下一次有控车变化时，之前最多留 50 条在内存里。提交 `74c93fb` |

## 修复后的验证（2026-12-29，代码到 `74c93fb`）

| 检查 | 结果 |
|---|---|
| `scripts/verify.sh --host` | 通过：铁律检查；单测 shared-core 327 条、shared-domain 556 条；androidApp 114 条，其中 5 条按开关跳过（修复前就有，没有新增）；Android 打包；鸿蒙 Kotlin 编译 |
| 截图基线 | 和基线一致，没有更新基线 |
| iOS | 在 Linux 上对 `74c93fb` 编译 `IosArm64`、`IosSimulatorArm64` 共享代码，通过。整包编译在 CI 最近一次通过的是 `fbf2b5d`（AI-05） |
| CI | [fbf2b5d](https://github.com/kirin233x/app-future/actions/runs/52426433505) 三个任务全部通过；[74c93fb](https://github.com/kirin233x/app-future/actions/runs/52429244001) 的 Android 和鸿蒙通过，iOS 被取消，没有跑 |
| 架构检查 | 通过：助手的公共代码不认识具体业务，车门、控车的说法由爱车模块登记（`Claim`）。[原有] `AssistantSession.kt` 512 行，接近上限 |
| 原有测试 | 没有删除、跳过或放宽。改过两处：`AssistantSessionTest` 的样例查询补上字段登记；`QueryOutputTest` 登记了几个平时没有值的新字段 |

没有验证：鸿蒙 HAP、三端真机、真实模型、真实后端。真实模型盲测之前，正式环境先关 `assistant_cloud_cards_enabled`，关掉后用本地默认卡片，`AssistantFallbackTest` 试过。

**没有宣布冻结，交独立复审。**

### AI-01 · 本地回答可能随无关问题发往云端

[CloudAgent.kt](https://github.com/kirin233x/app-future/blob/26b994d22df4547df6c1b69b7a94e3879762151b/shared-domain/src/commonMain/kotlin/com/carai/app/domain/assistant/CloudAgent.kt#L65-L70) · [QueryOutput.kt](https://github.com/kirin233x/app-future/blob/26b994d22df4547df6c1b69b7a94e3879762151b/shared-domain/src/commonMain/kotlin/com/carai/app/domain/assistant/QueryOutput.kt#L61-L66) · [Conversation.kt](https://github.com/kirin233x/app-future/blob/26b994d22df4547df6c1b69b7a94e3879762151b/shared-domain/src/commonMain/kotlin/com/carai/app/domain/assistant/answer/Conversation.kt#L21-L39) · [MessageSkill.kt](https://github.com/kirin233x/app-future/blob/26b994d22df4547df6c1b69b7a94e3879762151b/shared-domain/src/commonMain/kotlin/com/carai/app/domain/message/MessageSkill.kt#L182-L192)

本地查询经 observe 写入结构化缓存和对话历史。give 过滤了字段，却仍追加完整 reply.text，remember 又记录原问题和回答。用户在本地查评论后，下一轮问其他问题，云端请求可能带上评论标题。只改其中一个入口仍会遗漏另一个。

**修复**　按工具声明仅本地、经审核摘要或结构化白名单，未声明时默认仅本地。统一约束本地观察、云端直接查询、工具返回、追问、历史与局部重试。仅本地内容不得进入云端可读缓存。结构化输出不自动附带原始文案，错误返回同样要过滤。保留本地完整展示。

**回归**　用唯一测试标记分别污染本地问题、消息标题、未授权字段和错误原文。拦截 Fake LLM 实收的完整请求，断言跨轮和重试均无标记。正例验证允许的行程字段仍能用于追问和制图。

### AI-02 · 重查结果缺少记录权限校验

[CommandDiagnosis.kt](https://github.com/kirin233x/app-future/blob/26b994d22df4547df6c1b69b7a94e3879762151b/shared-domain/src/commonMain/kotlin/com/carai/app/domain/vehicle/CommandDiagnosis.kt#L63-L70) · [CommandDiagnosis.kt](https://github.com/kirin233x/app-future/blob/26b994d22df4547df6c1b69b7a94e3879762151b/shared-domain/src/commonMain/kotlin/com/carai/app/domain/vehicle/CommandDiagnosis.kt#L102-L109) · [VehicleManager.kt](https://github.com/kirin233x/app-future/blob/26b994d22df4547df6c1b69b7a94e3879762151b/shared-domain/src/commonMain/kotlin/com/carai/app/domain/vehicle/VehicleManager.kt#L153-L163)

首次 diagnose 校验 RECORDS。recheck 从本地 traces 寻找操作，checkResult(trace) 仅检查当前车辆和操作归属。权限被收回或自然过期时，不能只依赖页面清理旧卡片。

**修复**　诊断重查入口取数前和挂起返回后都校验登录会话、当前车辆、授权状态及当前时间下的 RECORDS 权限。无权限时不可从本地记录补答。将规则放在领域层，区分助手查历史和正常控车流程的结果确认，避免误伤后者。

**回归**　只有 CONTROL 没有 RECORDS、旧卡片点击前撤权、请求中权限到期、切车及重新登录。前置拒绝时查询次数为 0，迟到结果不显示、不存入上下文。所有诊断路径控车下发次数为 0。

### AI-03 · 有效期只写进工具描述

[QueryOutput.kt](https://github.com/kirin233x/app-future/blob/26b994d22df4547df6c1b69b7a94e3879762151b/shared-domain/src/commonMain/kotlin/com/carai/app/domain/assistant/QueryOutput.kt#L29-L38) · [Conversation.kt](https://github.com/kirin233x/app-future/blob/26b994d22df4547df6c1b69b7a94e3879762151b/shared-domain/src/commonMain/kotlin/com/carai/app/domain/assistant/answer/Conversation.kt#L21-L35) · [VehicleSkill.kt](https://github.com/kirin233x/app-future/blob/26b994d22df4547df6c1b69b7a94e3879762151b/shared-domain/src/commonMain/kotlin/com/carai/app/domain/vehicle/VehicleSkill.kt#L48)

08:00 查询车门已锁，08:30 追问「现在还锁着吗」。会话按数量保留结果，过期引用仍可能被模型、数据绑定或计算工具复用。

**修复**　每次调用独立记录采样或查询时间及有效期。当前状态在进入模型、绑定展示和计算前检查新鲜度，处理历史回答中的旧结论。过期后需要当前值则重新授权查询，失败时明确无法确认。历史回放保留当时时间，不能冒充当前状态。明确无有效期字段的历史语义。

**回归**　用 FixedClock 覆盖截止前、恰好到期、到期后、刷新失败和同工具两次调用。断言旧 ref 不能作为实时值，历史快照仍能回看，旧值不会通过模型历史或计算结果重新出现。

### AI-04 · 时间戳不能唯一标识一次控车

[CommandDiagnosis.kt](https://github.com/kirin233x/app-future/blob/26b994d22df4547df6c1b69b7a94e3879762151b/shared-domain/src/commonMain/kotlin/com/carai/app/domain/vehicle/CommandDiagnosis.kt#L81-L89) · [CommandDiagnosis.kt](https://github.com/kirin233x/app-future/blob/26b994d22df4547df6c1b69b7a94e3879762151b/shared-domain/src/commonMain/kotlin/com/carai/app/domain/vehicle/CommandDiagnosis.kt#L102-L109) · [DiagnosisSkill.kt](https://github.com/kirin233x/app-future/blob/26b994d22df4547df6c1b69b7a94e3879762151b/shared-domain/src/commonMain/kotlin/com/carai/app/domain/vehicle/DiagnosisSkill.kt#L160-L176)

选择、重查和反馈沿用了 at。相同时间的本地与服务端记录可能选错，重查甚至只按时间取第一条。多个本机候选也会默认取最近一次。

**修复**　本地用 operationId，服务端用 CommandRecord.id，保留来源。按钮传会话内不透明引用，绑定账号、车辆、权限和操作，时间仅用于展示和筛选。无可靠关联契约时不合并两种来源。明确问最近一次可选最近项，否则有歧义先让用户选。引用失效要求重新查询，禁止退回时间匹配。

**回归**　同毫秒不同指令、同毫秒不同来源、同一指令连续多次、候选顺序变化、旧卡片失效。选中第二条后核对重查与反馈草稿都指向该条，不向模型暴露真实编号。

### AI-05 · 判定反向操作后可能找不到依据

[CommandDiagnosis.kt](https://github.com/kirin233x/app-future/blob/26b994d22df4547df6c1b69b7a94e3879762151b/shared-domain/src/commonMain/kotlin/com/carai/app/domain/vehicle/CommandDiagnosis.kt#L90-L98) · [DiagnosisSkill.kt](https://github.com/kirin233x/app-future/blob/26b994d22df4547df6c1b69b7a94e3879762151b/shared-domain/src/commonMain/kotlin/com/carai/app/domain/vehicle/DiagnosisSkill.kt#L142-L150)

REVERSED 用全量记录判定，摘要却从最近 6 条证据中用 last 重新查找。一次解锁成功、随后锁车成功、再发生 6 次相关失败时，关键锁车证据可能已被截掉，生成摘要会抛异常。

**修复**　在判定时保留具体反向操作，摘要、时间线和反馈共用同一条证据。展示截断优先保留主题和判定依据。证据不完整时降级为无法确认，不编造时间，不只把 last 改成可空后吞掉异常。

**回归**　明确选中上述首次成功解锁，覆盖恰好 6 条、超过 6 条、多次反向操作。断言本地和云端查询均无异常，摘要中的动作和时间对应同一条证据。

### AI-06 · 数字存在不代表字段正确

[NumberCheck.kt](https://github.com/kirin233x/app-future/blob/26b994d22df4547df6c1b69b7a94e3879762151b/shared-domain/src/commonMain/kotlin/com/carai/app/domain/assistant/answer/NumberCheck.kt#L14-L29) · [CloudAgent.kt](https://github.com/kirin233x/app-future/blob/26b994d22df4547df6c1b69b7a94e3879762151b/shared-domain/src/commonMain/kotlin/com/carai/app/domain/assistant/CloudAgent.kt#L129-L151)

电量 68%、车速 85 km/h 时，「电量 85%」里的数字能通过集合检查。当前 unchecked 只提示用户，不能保证字段语义。

**修复**　关键车辆指标、交易金额和操作状态使用有类型的字段引用或可信本地格式化，校验字段、标签、单位、来源及时间。无依据时不展示为确认事实。普通知识回答保持自由表达。流式片段和最终答案执行相同策略。

**回归**　错误字段、正确数字配错单位、跨轮引用、缺值、合法计算和普通 Markdown 编号列表。检查流式首屏、最终内容及回放。

### AI-07 · 主动提醒去重集合持续增长

[UnlockNotice.kt](https://github.com/kirin233x/app-future/blob/26b994d22df4547df6c1b69b7a94e3879762151b/shared-domain/src/commonMain/kotlin/com/carai/app/domain/vehicle/UnlockNotice.kt#L104-L134)

handled 追加已处理编号，未随判定窗口淘汰。长期运行时会保留不再参与判断的编号。

**修复**　按有效时间窗口和归属清理，容量与可见账本范围相匹配。不得因切车再切回、容量清理或时间边界重复提示。保持用户关闭后 24 小时静默和成功撤回规则。

**回归**　用可控时钟连续模拟多批独立失败、重复回调、超时、切车返回、成功恢复及静默期。验证去重存储有界，同一问题只提示一次。

## 复审与放行

- 运行 `python3 tools/check/rules.py`、新增回归测试及 `bash scripts/verify.sh`，宿主或 UI 变更按仓库要求追加验证。保留正常解锁需确认、诊断零下发、离线默认卡片和 Markdown 回放的正向用例。不得放宽断言或改检查规则换取通过。
- 基线 [26b994d 的 CI](https://github.com/kirin233x/app-future/actions/runs/52412010318) 通过 Android 和鸿蒙 Kotlin，iOS 取消。[8331dcd 的 CI](https://github.com/kirin233x/app-future/actions/runs/52366406091) 通过 iOS，二者仅差 M10.md。修复后须针对新代码重新验证。HAP、三端真机、真实模型与后端联调分开记录。
- [Flags.kt](https://github.com/kirin233x/app-future/blob/26b994d22df4547df6c1b69b7a94e3879762151b/shared-domain/src/commonMain/kotlin/com/carai/app/domain/config/Flags.kt#L15-L19) 中云端卡片默认开启。真实模型盲测通过前建议正式环境显式关闭 assistant_cloud_cards_enabled，并验证本地降级。该开关只控制卡片，不能替代 AI-01 的数据保护。
- 本轮不扩建通用主动运维框架。P1 全部通过回归后交独立复审，未完成的 P2 逐项说明影响和后续安排。
