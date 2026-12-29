# M10 最终质量治理：可信业务事实

2026-12-29 · 基线 `174e4d9` · 接在 [M10.md](M10.md)、[M10-review.md](M10-review.md) 之后，任务 AI-08 至 AI-11。**没有宣布冻结，等独立复审。**

目标：**模型越聪明体验越好；模型出错时，业务事实和安全仍有保障。** 模型决定展示什么、怎么组合、怎么分析；事实的值、单位、时间、状态文案和严重程度只由客户端根据查到的数据决定。

## 1. 现有问题

| 编号 | 问题 | 位置（基线） |
|---|---|---|
| AI-08 | 只要有一份没过期的旧数据符合说法就放行，之后查到的新状态不起作用 | `NumberCheck.states` 的 `data.keys.any` |
| AI-09 | 没查过数据、句子里又没有「现在」这类词，就整句放行 | `NumberCheck.sentence` 的 `free` |
| AI-10 | 回答用的是生成开始时的数据；记住回答时才算有效期，数据全过期了反而变成「永不过期」 | `CloudAgent.LiveAnswer`、`Conversation.remember` |
| AI-11 | 主要靠正则认模型写的话：漏认一种说法，错误的事实就显示出来 | `NumberCheck`、`Claim` |

## 2. 设计

```
用户的话 → CloudAgent ──工具调用──→ 业务模块（QueryOutput 登记字段）
                │                         │ 结构化数据
                │                         ▼
                │              FactStore  可信事实管理
                │              归属（登录、车、权限）· 版本（采样时间、查询先后）
                │              有效期 · 被控车等操作影响过没有
                │                         │ FactView：此刻能用的事实
                ▼                         ▼
      模型的展示决定 ───────────→ AnswerProtocol + NumberCheck
      正文 / 事实 / 推测 / 卡片     引用、单位、时间、严重程度由客户端写
                                          ▼
                              MessageBlock（正文、卡片）→ Kuikly → 三端
```

**模型写错时往哪边倒**，是这次最主要的变化：

| | 以前 | 现在 |
|---|---|---|
| 引用数据 | 核对名称和单位 | 同左，另外不是最新的由客户端带上时间 |
| 模型自己写状态 | 认得出是错的才拦，认不出就放行 | **说到登记过的对象和状态，又证明不了是对的，就不显示**，换成客户端写的事实或「没有核实」 |
| 控车结果、订单这类 | 和别的一样 | 模型的文字不能当结论，只显示它引用的事实，句子由客户端写 |
| 没查过数据 | 基本不管 | 同样检查；一般常识、建议、假设照常显示 |

不需要认出所有说法：正则只用来**放行**写对了的句子，漏认的结果是多显示一句真实的状态，不会漏出错误的。

### 模块职责

| 类 | 职责 |
|---|---|
| `QueryOutput` / `DataField`（扩展） | 业务模块登记事实：名称、单位、句子怎么写、严重程度、采样时间在哪、哪些参数决定数据范围、什么操作会让它不可信、是不是高风险 |
| `fact/FactDefinitions`（新） | 全部登记的索引，随 `AssistantRegistry` 建一次，不认识具体业务 |
| `fact/FactStore`（新，从 `Conversation` 拆出） | 每次查询一份记录；判断归属、有效期、是不是最新 |
| `answer/NumberCheck`、`CardCheck` | 核对模型写的内容，记下回答实际用了哪些数据 |
| `answer/FactBlocks`（新） | 把「事实」「推测」块和卡片里的 `fact` 写成现有的正文块、卡片块 |
| `Conversation` | 只管说过的话，每个回答记着自己用了哪些数据 |

没有新建第二套数据系统、渲染引擎或 Agent：`MessageBlock`、`UiNode`、`DataContext`、三端界面都不改。

### 事实的三种用法

- **当前**：同一个对象（功能 + 决定范围的参数 + 归属）里采样时间最新的一份。没有采样时间的按发出查询的先后，不按到达先后。
- **历史**：被新结果替代的、之后又控制过的，仍能引用，客户端自动带上「（12月29日 08:00 的情况）」。
- **对比**：每份数据各有编号，可以同时引用；当前的不带时间，旧的带。

最近一次查询失败、或没有返回某个字段时，这个字段就没有「当前」值，旧的只能当历史。过期（`validMinutes`）的完全不能引用，和 AI-03 一样。

### 协议

`answer` 工具加两种块，卡片加一个属性，都是新增，版本号仍是 1：

```json
{"id":"a","type":"fact","ref":"vehicle_status_2.doors","presentation":"sentence"}
{"id":"b","type":"inference","text":"可能是车在地下车库，信号不好","basis":["command_diagnose_1.result"]}
{"id":"c","type":"card","node":{"type":"StatusBadge","props":{"fact":"$ref:vehicle_status_2.doors"}}}
```

- `presentation`：`sentence` / `inline` / `metric` / `badge`，其他图表继续用卡片。
- `inference` 必须写依据，显示时由客户端标明「推测，没有核实」并列出依据。
- **版本**：`version` 只在不兼容时才加。不认识的块只影响它自己（原有行为），所以新增块类型不用加版本；历史存的是显示结果，不是协议，旧历史照样能打开。

### 回答的约束等级

由客户端决定，模型不能降低：

- **默认**：自由表达，事实按上面的规则核对。没有单独的「普通问答」等级，因为没说到业务状态时本来就不改。
- **严格**（`QueryOutput(strict = true)`）：这一轮查过，或手头有数据、问的又是它时，模型的文字不显示，只显示它选的事实、推测块和登记过的操作；它什么都没引用时，显示客户端写的结论。

## 3. 公共接口变化

都在 `shared-domain` 的助手里。新增参数都有默认值，旧写法不用改：`QueryOutput(scope, doubts, strict)`、`DataField(observed, say, level, levelPath)`、`CloudAgent(owner)`、`AssistantRegistry.facts`。`Claim` 改了写法（第一个参数是 `path`，另加 `roots`、`implied`、`words`、`instead`），仓库里的都已迁移。`shared-core`、`shared-uikit`、宿主、构建脚本都没有动。

**给云端的数据多了一项**：`order_latest` 以前只在手机上显示，现在把最近一笔订单的**状态和金额**交给大模型，否则订单的说法没有数据可以核对。商品名、收件人、运单号仍然不给。用户已同意（2026-12-29）。

## 4. 风险和退路

- 误伤：正常的句子被换成真实状态。用一组常识、建议、代码、表格的例子测试。
- 退路：`assistant_cloud_cards_enabled` 关掉后只回文字，`assistant_cloud_enabled` 关掉后全走本地，都不受这次影响；每个提交可以单独撤回。

## 5. 进度

| 阶段 | 内容 | 状态 | 证据 |
|---|---|---|---|
| 1 | 架构分析、性能基线 | 完成 | 本文；基线见第 6 节 |
| 2 | AI-08 最新状态、AI-10 生命周期 | 完成 | `LatestFactsTest` 11 条：修复前 8 条失败，修复后通过；shared-domain 单测 567 条通过 |
| 3 | AI-11 事实协议 | 完成 | `FactBlocks`、`FactDefinitions`；`TrustedFactsTest` |
| 4 | 迁移车况、控车结果、诊断、订单，AI-09 | 完成 | `VehicleSkill`、`DiagnosisSkill`、`OrderSkill`；`TrustedFactsTest` |
| 5 | 非车辆业务接入验证 | 完成 | `BusinessFactsTest`：假想的保险业务只写 Skill |
| 6 | A01–A25 和回归 | 完成 | 见第 7 节；原有 556 条 domain 测试一条没改，全部通过 |
| 7 | 三端构建、性能对照、架构检查 | 完成 | 见第 6、8 节 |

## 6. 性能

固定输入，JVM，只用来前后比较。同一台机器上两个版本轮流各跑两次。

| 场景 | 基线 `174e4d9` | 改完 |
|---|---|---|
| 1 万字正文，8 字一段，从请求到写完（domain，5 次取中位数） | 258、272 ms | 298、317 ms，**慢约 15%**，平均每段多 0.03 ms |
| 20 块混排，每块引用数据（domain，5 次取中位数） | 14、14 ms | 15、16 ms |
| 长文在助手页的指令总数（`AssistantStreamTest`） | 23073、23129 | 23065、22978 |
| 长文 Kuikly 线程每帧，中位数 | 125、119 us | 121、123 us |
| 长文内存 | 190、192 MB | 191、192 MB |
| 短答、混排的指令总数 | 317、335；1491、1482 | 322、317；1562、1529 |

登记的索引只建一次（约 0.7 ms），整行核对过的不重复核对。真机没有测。首字耗时取决于模型，这次没有增加请求。

## 7. 验收场景

模型的输出都是写死的：证明的是**不管模型说什么，客户端显示得对不对**，不是真实模型的水平。

| 编号 | 测试 |
|---|---|
| A01 A02 A03 | `TrustedFactsTest.statementsAgainstTheData`、`NumberCheckTest.valueOfAnotherField` |
| A04 | `TrustedFactsTest.nothingIsConfirmedWithoutData`（40 多种说法）、`shortAnswersCountToo` |
| A05 | `TrustedFactsTest.unknownResultStaysUnknown` |
| A06 | `TrustedFactsTest.partialDataProvesOnlyWhatItHas` |
| A07 A08 A14 | `LatestFactsTest.onlyTheNewestIsCurrent`、`reportTimeDecides` |
| A09 A10 | `LatestFactsTest.expiresWhileAnswering`、`newStatusArrivesWhileAnswering`；`TrustedFactsTest.nothingFalseFlashesWhileStreaming` |
| A11 A12 A13 | `LatestFactsTest.ownerChangesWhileAnswering`、`accessExpiresWhileAnswering`；`AssistantHistoryTest.changesOfOwnerClearEverything` |
| A15 | `LatestFactsTest.calculationsFollowTheirInputs` |
| A16 A18 | `TrustedFactsTest.severityComesFromTheBusiness`、`misleadingCardTitles` |
| A17 A21 | `TrustedFactsTest.factsInEveryForm` |
| A19 | `TrustedFactsTest.generalKnowledgeIsUntouched`（约 30 种说法） |
| A20 | `BusinessFactsTest` |
| A22 | `AssistantFallbackTest.withoutCloud` |
| A23 | `TrustedFactsTest.diagnosisNeverControls` |
| A24 | `AssistantHistoryTest.historyIsReadOnlyAndNeverRunsAnything` |
| A25 | `TrustedFactsTest.expiredFactsDoNotComeBack` |

## 8. 工程验证（`98f3242`）

| 检查 | 结果 |
|---|---|
| `scripts/verify.sh --host` | 通过：shared-core 327、shared-domain 586、androidApp 114（其中 5 条是原来就按开关跳过的） |
| iOS 共享代码交叉编译（Linux） | 通过 |
| 截图基线 `scripts/baseline.sh` | 和基线一致，界面代码没有改 |
| 三端 CI | 同一次运行里 Android、iOS、鸿蒙 Kotlin 都通过：[98f3242](https://github.com/kirin233x/app-future/actions/runs/52440409999) |

架构检查：通过。

- 核心（`assistant/fact`、`assistant/answer`、`CloudAgent`）只引用 `assistant` 和 `genui`，不引用任何业务模块，也没有引用 Kuikly；车辆、订单的说法、句子、颜色都在各自的 Skill 里。
- 查到的事实只有 `FactStore` 一份，`Conversation` 只记说过的话。
- 删掉一个业务，只要删它自己的 Skill 和组装处的一行。
- [原有] `AssistantSession.kt` 513 行，接近 600 行上限。

## 9. 没有解决的和遗留风险

- **没有用真实模型验证过**。上线前按 [assistant-data](docs/guide/assistant-data.md) 第 4 节盲测，没过之前建议正式环境关掉 `assistant_cloud_cards_enabled`。
- 没登记过的叫法、绕着说的话拦不住（「小白今天可以安心停在外面」）；引用对了但把「上周」说成「这周」、把计算结果说成别的项目，也看不出来。
- 宁可少说：没有数据时，个别讲道理的句子也会被换成「没有核实」。
- 没有退款接口，退款的说法一律不显示。控车失败的标准原因码仍要后端提供。
- 没有在真机上测过。
