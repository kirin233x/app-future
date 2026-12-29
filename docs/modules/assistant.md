# 助手

**职责**：听懂用户的一句话，调用 App 里的功能，用文字、动态卡片、打开页面或确认卡片回应。语音还没有接入：接入后把识别出的文字交给 `AssistantSession.send(text)` 即可。

**位置**：`domain.assistant`（功能表、会话、理解）· 各业务模块的 `XxxSkill` · 页面 `Pages.ASSISTANT`（`ui/assistant/`）· 训练工程 [`intent-model/`](../../intent-model/README.md)。入口：主页底部右侧的圆钮（大屏在侧边导航最下面）、搜索没有结果时。带着一句话打开：`Router.push(Pages.ASSISTANT, mapOf("q" to "附近有充电站吗"))`，只预填输入框，由用户点发送。

## 一句话怎么处理

```
用户原话
 ├─ 1. 和某个功能的 examples 完全一致，或符合 patterns 里的固定句式 → 直接命中
 ├─ 2. 手机上的小模型：把握 ≥ 0.8 执行；「开空调然后锁车」会拆成两步
 ├─ 3. 云端大模型（配置了 llm.*、设置里和远程开关都没关、没有熔断）：可以查询后用正文和卡片混排回答，或要求调用功能；文字边生成边显示
 └─ 4. 都不行：把握 0.45～0.8 时问「你是想…吗」，否则给几个例子
        ↓ 不管来自哪里（包括卡片按钮），都走 AssistantSession.invoke
 清洗参数 → 取值是否合理 → 前置条件（登录 / 协议 / 绑车）→ 高风险先出确认卡片，再验证指纹或面容 → 执行
```

模型只决定「调用什么」，能不能执行由代码决定。确认卡片 2 分钟后过期；期间换了车或重新登录过也作废。设备没有录入指纹或面容时，确认卡片就是唯一的一次确认。

**问原因或结果**（「为什么解锁不了」「刚才失败了吗」「解锁失败，帮我再试试」）整轮只读：本地、云端、卡片按钮、补参数都只能用 `QUERY` 功能，也不会留下等确认的操作。要再试一次，用户得另外说「帮我解锁」，照常走确认。判断在 `understand/Inquiry`，拦截在 `AssistantSession.invoke` 和 `CloudAgent`；要搜索、要发布的内容里带「为什么」不算。

## 加一个功能

以「查最近的订单」为例（`domain/order/OrderSkill.kt`）：

```kotlin
class OrderSkill(private val orders: OrderRepository) : AssistantSkill {
    override val id = "order"
    override val group = SkillGroup.SHOPPING                       // 「能做什么」里归到哪一组
    override val functions = listOf(
        AssistantFunction(
            name = "order_latest", title = "查最近的订单", risk = FunctionRisk.QUERY,
            description = "查询最近一笔商城订单的商品和状态",          // 给大模型看
            examples = listOf("我的订单到哪了", "查订单"),            // 用户原话，第一条会当引导语
            requires = setOf(LoginRequired),
        ) { call -> latest() },                                     // 返回 AssistantReply；带参数的例子见 MessageSkill
    )
}
```

1. 在本模块 `XxxGraph` 的 `skills` 里登记，助手页右上角的「能做什么」会自动列出来（点一条等于说出它的第一条 `examples`）。需要认识页面的（打开页面、扫码）写在 `ui/assistant/AssistantSkills.kt`，排在业务模块后面。所有技能在第一次用到助手时才创建，启动和后台拉起时不要碰 `graph.assistant`；只是「打开某个页面」，在那里的页面表加一行就行，「打开 xx」「去 xx」「xx 在哪」会自动听得懂（和别的功能撞了，先登记的优先，如「爱车在哪」是找车）；页面里能办的事（「取消我的预约」「退出登录」）写进那一行的 `tasks`，助手会带用户过去，不替用户操作。列表页想接住卡片里「查看全部」带来的条件，在那一行写 `filterable = true`，页面读 `filter` 参数（认不出的取值要忽略），例子见充电站列表。
2. 到这一步，原话和大模型就能用了。要让**本地模型**听懂各种说法，在 `intent-model/` 加语料重新训练（步骤见那里的 README）。
3. 单测参考 `AssistantSessionTest`；`registeredPhrasesReachTheirOwnFunction` 会检查登记的说法没有被别的功能抢走、没有丢参数（带参数的说法写进 `patterns` 或 `sayings`，不要写进 `examples`）；`everyModelIntentHasAFunction` 会检查模型认识的意图都有对应功能。

**固定句式**：说法固定、只有参数会变的，写进 `patterns`，不用训练模型，离线也能用。`搜索{keyword}` 取任意内容，`充到{percent:number}就停` 只取数字。整句对上才算，按书写顺序匹配。它排在模型前面，所以只写不会有第二种意思的说法：`找{keyword}` 会把「找充电站」抢走，不要这样写。 参数里可能有「半」这类数字以外的说法时用 `{参数名}`，再由 `problem` 检查，例如「静音{hours}小时」能听懂「静音一个半小时」。

参数有取值范围时，在 `FunctionParam` 里写 `problem`（返回不合理的原因）：不合理的值不会执行；本地模型给出这种值多半是整句听错了，会改问云端，没有云端就说明原因并反问。

缺必填参数时助手会反问，文案写在 `FunctionParam.ask`（如「想搜什么？」），用户的下一句当作答案，常用的答案写进 `replies` 让用户直接点；说「算了」或说了另一句明确的指令就作废。答案有固定范围的，写上 `isAnswer` 判断像不像答案，用户换了话题就不会被误当成答案。本地模型没学过的参数写 `find`，自己从整句话里找（「这个月开了多少公里」→「这个月」），查不了的说法也要认出来并说明，例子见 `DrivingReportSkill` 和 `StatusTopic`（问「车锁了吗」就先答锁没锁）、`StationWish`（找充电站的条件）、`message_unread`（「谁评论了我」只答评论）。拿不准时问的「你是想 xx 吗？」可以回答「是的」「不是」。「搜索」「屏蔽消息」这种只说了一半的话写进 `openers`，完全一致时直接反问。「能做什么」列表优先展示第一条 `openers`；会改设置又带必填参数的功能必须写，否则点一下就会照示例里的取值改掉用户的设置。

**查询要登记能给出什么数据**（`output = QueryOutput(..)`），大模型才能自己组合和换样式显示：

```kotlin
output = QueryOutput(
    covers = "一个自然月", source = "充电记录", validMinutes = null, access = "授权用车需要「查看记录」权限",
    fields = arrayOf(number("cost_yuan", "花费", "元"), number("days[].kwh", "当天充电量", "度"), text("days[].label", "星期")),
)
```

- 数据放在 `AssistantReply.data`（`Card` 本来就有，`Text` 传 `data = ..`）。数字就给数字，单位写在登记里，不要拼成「12 公里」这样的文字，否则不能比较。
- **只有登记过、类型对得上的字段才会交给大模型**。车架号、位置、手机号、运单号不要登记。没有的数据就不给，不能填 0。
- **没有登记的查询只在手机上显示**（未读消息、屏蔽名单、订单…）：大模型可以要求显示它，但拿不到内容；和别的查询一起问时，会请用户单独问这一项。
- 默认卡片上的那句话不会给大模型。没有数据、数据不完整这类说明要让它知道，写成 `note` 字段（`QueryOutput.NOTE`），里面不能有别人写的文字。`QueryOutputTest` 会用真实业务代码检查登记的和返回的是否一致。
- `validMinutes` 会真的执行：从查询的时刻算起，到时间后这份数据和用过它的回答都不再给大模型，引用显示「--」，也不能计算，由它算出来的结果一起过期。需要现在的情况时模型得重新查，查不到就说无法确认。屏幕上和历史里当时的回答不变。写 `null` 的是一段时间的历史数据，以后也能引用，但只说明截至查询时刻（`AnswerFreshnessTest`）。
- 同一个功能查两次得到 `trip_summary_1`、`trip_summary_2` 两份，互不覆盖；相减、百分比、合计由 `Calculator`（工具名 `calculate`）算，缺数据或单位不同就说明算不了。

| 风险 | 什么时候用 | 执行方式 |
|---|---|---|
| `QUERY` | 只读 | 直接执行；大模型可以拿结果继续回答 |
| `LOW` | 随手能撤销：开空调、锁车、打开页面 | 直接执行 |
| `HIGH` | 影响人身或财产：解锁、开窗、开后备箱 | 确认卡片 + 身份验证 |

拿不准就往高了定。`HIGH` 的功能要写 `target`：出卡片时固定操作的是哪辆车、什么指令，执行时把 `call.approval` 交给业务代码检查，例子见 `VehicleSkill.control` 和 [verify](verify.md#操作确认-graphapprover)。

| 返回 | 效果 |
|---|---|
| `Text(text, suggestions, undo)` | 一句话 + 可点的快捷回复。改了用户设置的要写 `undo`（怎么改回去），助手会附「撤销」；例子见 `NotificationSettings.changeByAssistant` |
| `Open(page, text, params)` | 打开页面，页面自己的前置条件照常生效 |
| `Card(text, dataKey, data, dsl)` | 动态卡片。DSL 与组件见 `domain/genui/registry/ComponentRegistry.kt`，例子见 `VehicleSkill` |
| `Failed(text)` | 失败原因 |

**只能马上做的功能**写 `immediate = true`（控车都是）：用户说「十分钟后打开空调」「每天早上七点开空调」时，助手会说明不能定时，问要不要现在做。「我十分钟后出发，先开空调」照常马上执行。判断在 `understand/SpokenDelay`。

**可以连着说的短命令**写进 `chain`：「锁车关空调」「锁车开空调 26 度」没有停顿词，整句完全由这些短句拼成时按顺序都执行，最后一个可以带参数。只写意思唯一的命令，不写「车锁了」这种也可能是陈述的话。听出一个动作、但句子里还有另一个 `chain` 命令时，不直接执行，先问（有云端时交给云端）。

「别打开空调」这类否定词加功能原话（`examples`）的，统一回「好的，先不打开空调」，不用每个功能自己处理。

**本地模型还没学过的功能**：加热、除霜和车辆模式（`FeatureSkill` 生成的 `seat_heat_on` 等）、`scene_run`（执行用车场景）、`charging_cost`（充电花费）、`charge_limit`（充电上限）、`order_shipping`（查物流）、`check_in`（签到）、`search`（搜索）、`charge_schedule`（预约充电）、`quiet_hours`（每天定时免打扰）、`ac_adjust`（空调再低两度、车里太热了）、`notify_status`（为什么收不到通知）、`push_on` / `push_off`（推送总开关）、`sender_block` / `sender_unblock` / `sender_blocked`（按昵称屏蔽某个人、屏蔽名单）、`dnd_on` 的时长和「到几点」（「打开免打扰」本身学过）。没有云端时只认 `examples` 里的原话和 `patterns` 里的句式；换种说法可能答非所问，例如「电池别充太满」。攒到真实语料后加进 `intent-model/` 重训。

## 回答由块组成

一条消息是按顺序排的几块（`assistant/answer/MessageBlock`）：`Text`（Markdown）、`Card`（动态卡片）、`Pending`（还没写完的卡片，只占位）、`Broken`（显示不了，说明原因）。界面只认识块：旧的 `Reply`、`Card` 由 `AssistantMessage.blocks` 换成块，功能照原来的写法返回就行。高风险确认卡片由会话自己生成，不是块，模型造不出来。

大模型的回答有两种写法，由**有没有调用 `answer` 工具**区分，不看内容像不像 JSON：

- 直接回复文字：整段是 Markdown，以 `{` 或反引号开头也照常显示；
- 调用 `answer`：参数是下面的协议，格式说明和校验在 `AnswerProtocol`。

```json
{"version": 1, "blocks": [
  {"id": "a", "type": "markdown", "text": "这周开了 {{trip_summary_1.distance_km}} 公里"},
  {"id": "b", "type": "card", "node": {"type": "Chart", "props": {}}}]}
```

| 情形 | 结果 |
|---|---|
| 某一块类型不认识、卡片写错、没有内容 | 这一块显示「这一部分没能显示」，其余照常 |
| id 重复或没写 | 重新起名，内容照常显示 |
| 版本不认识 | 提示更新 App，不显示原文 |
| 超过 30 块或正文超过 2 万字 | 显示前面的，说明后面的没显示 |
| 没生成完就断了 | 已经完整的块保留 |
| 引用的数据没有 | 显示「--」，不会变成 0 |

数据里的文字（昵称、商家名、控车记录的说明…）填进 Markdown 前会转义，里面的链接和标记不生效。

## 谁来决定怎么显示

| 问法 | 谁回答 | 样子 |
|---|---|---|
| 「这周开了多少公里」，本地认得出 | 本地，不联网 | 功能自带的默认卡片 |
| 「总结一下」「和上周对比」「用表格」，或一句话问了几样 | 云端，出错或没有云端时退回本地默认卡片 | 模型自己选组件和顺序 |
| 「只说一句」「不要图表」 | 云端 | 只有文字：这一次不把卡片工具给模型 |
| 开空调、锁车 | 本地 | 和以前一样 |

判断在 `understand/Presentation`。模型看得到的是登记过的字段，长列表只给前 10 项，画图时引用整个数组。查到的数据整次会话都留着（最近 12 份），追问可以继续引用；本地答过的查询也会记下登记过的字段，原话和回答不记；清空对话就没有了。

模型在正文里自己写的数字，如果在查到的数据和用户的话里都找不到，回答下面会提示「部分数字不是查询得到的，请核对」（`NumberCheck`）。

## 生成、停止、断流和历史

- **生成**：`CloudAgent` 报告 `AnswerEvent`（开始、查询进度、文字增量、块更新、块完成、结束、停止、失败），每个事件带第几次提问和序号；`AnswerState` 拼成要显示的块。别的提问的、重复的、结束后才到的事件一律不要，早到的等前面的到了再用。
- **停止**：`session.stop()`，已经显示的文字留着，之后到的不要。已经发给车的指令收不回来，会这样告诉用户，结果以用车记录为准。
- **断流**：留下写完的块和正文里完整的段落，后面说明断了，用户可以点「补上没显示的部分」（`session.retry(id)`）。重试只问模型缺的那一块，数据用已经查到的，整轮只能查询；用到的数据已经过期时整条重新回答。什么都没写完时按没有云端处理。
- **历史**：`AssistantHistory` 在账号自己的空间里存最近 40 条、7 天内的对话：正文、去掉按钮的卡片和卡片用到的数。不存模型上下文和确认凭证，打开旧对话不会重新查询；每个旧回答下面标着时间。电话、车架号脱敏后再存。
- **清理**：对话属于「哪次登录 + 哪辆车 + 哪些权限」（`AssistantOwner`）。换号、退出、注销、换车、授权变化时，屏幕上的、模型记得的、存下来的一起清掉，正在回答的停下；助手没打开时由启动任务 `assistant_history` 清理。刚登录、刚绑上车不清，「继续」才接得上。

## 为什么控车没成功

用户问「为什么我解锁不了」时，由 `DiagnosisSkill`（爱车模块）回答，全程只查询。

- **证据**只有两种：这部手机这次登录发出的（`VehicleManager.traces()`，只读），和服务端的用车记录。两边没有能对上的编号，时间接近的只标「可能是同一次」，对不上时说明不能确定。车况只有最近一次，不拿来解释以前。
- **结果和原因分开**：`CommandResult` 是做成了没有，`CommandCause` 是能核实的原因，目前只有「没有发出去」和「服务端用错误码说没有权限」两种。服务端返回的文字不能拿来下结论，只在卡片上标明「未核实」显示。以后服务端有标准原因码，在 `CommandOperation.trace` 里加映射，并在 `CommandCause` 加一项。
- **指的是哪一次**：卡片按钮带的是 `CommandEvidence.ref`，一个临时编号，绑着登录、车、授权和那条记录，看不出原来的编号，也不给大模型。时间只用来显示和筛选，两条可能一样。编号失效或记录没了就请用户重新问，不会按时间找一条差不多的。
- **不止一次时先问**：这部手机上做过几次、用户没说是哪次，列出来让他选；说了「刚才」「上次」才取这部手机上最近的一次。用车记录里的可能是别人操作的，有几条就一定要选。
- **判定依据留着**：成功之后又有相反的操作、两边结果相反，用来判定的那一条放在 `Diagnosis.against`，摘要、时间线、反馈都用它；时间线最多 6 条，先保证问的那次和依据都在。
- **没有结果 ≠ 失败**：超时说「可能已经执行了」，可以再查一次结果，不会重新发。
- **权限**：没有「查看用车记录」的授权时直接说明，不拿手机里的记录代替。问原因、再查一次结果都在发请求前和回来后各检查一次（`CommandDiagnoser.viewer`）：换号、换车、收回授权、授权到期，结果不显示也不留在上下文里。控车页确认刚下发的结果用 `VehicleManager.checkResult(order)`，不需要这项权限。
- **给大模型的**只有操作、结果、多少分钟前、是否核实；没有车架号、操作人、具体时刻、服务端原文。
- **联系支持**只打开填好事实的反馈草稿，由用户自己提交。
- 走近车、用钥匙开锁没有记录，会直接说查不到，不拿远程解锁的记录回答。

别的模块要解释自己的失败，照这个写一个只读的 `XxxSkill`，用 `explains` 说明哪些问句归它。

## 解锁连续失败的提醒

`graph.car.unlockNotice`（`UnlockNoticeCenter`），在车辆控制页显示一张卡片。用户在同一页打开开关才会提醒，每个账号分开记。

- **触发**：10 分钟内在这部手机上解锁明确失败两次、之后没有成功。阈值在 `UnlockNoticeRule`。没有结果的、合并的点击、别人的操作、别的车都不算；同一次失败只用一次。
- **撤掉**：解锁成功、过了 10 分钟、关开关、换车、退出登录、授权没了，都马上撤。点关闭或「提醒有误」后，这辆车一天内不再提醒；用户自己问助手不受影响。
- **不做的**：不轮询、不联网、不控车。「查原因」只是打开助手并填好问题，由用户发出。
- **计数**只在手机上（调试面板能看），不上报。「后来解锁成功」和用户点的「已解决」分开记，不能当成提醒的功劳。
- 出问题时用远程开关 `unlock_notice_enabled` 整个关掉，已经显示的也会撤掉。

以后加充电、订单的提醒，也用这套规则：先有能核实的结果，再谈提醒。

## 动态卡片

沿用原来的 GenUI 引擎（`domain/genui`）：DSL → `DslParser` 校验 → `RenderNode` 渲染。大模型只能用登记过的组件和功能，写错的部分丢弃，不会执行。能用哪些组件看 `graph.cardComponents`：公共的加上业务模块在 `XxxGraph.cards` 登记的（如爱车的 `TireBoard`），新增步骤见[手册](../guide/ai-cookbook.md)，提示词会自动带上。

| 要显示 | 用 |
|---|---|
| 一个数 | `Metric` |
| 有满量程的数（电量） | `Gauge` |
| 几天的变化 | `Chart` |
| 两三份数据对比 | `Table` + `TableRow` |
| 经过、进度 | `Timeline` |
| 几条同类的东西 | `List` + `ListItem` |
| 几个操作 | `ActionGroup` + `Button` |

图表用 `Chart`，和 `List` 一样绑定数组：`{"type":"Chart","props":{"title":"每天里程","source":"$ref:driving_report.days","label":"$ref:item.label","value":"$ref:item.distance_km","unit":" km","variant":"bar"}}`，`variant` 可选 `bar` / `line`。例子见 `DrivingReportSkill`。

服务页的运营楼层用同一套引擎，但权限表是单独的，见 [ops-card](../guide/ops-card.md)。

原来的演示页留在工具箱里（`Pages.GENUI`）。

## 隐私

- 本地模型在手机上运行，不联网。
- 云端默认开启但需要配置 `llm.*`；用户可以在「设置 → 助手使用云端大模型」关闭。
- 开场的快捷按钮按这个账号最近的使用次数排（`AssistantHabits`）：只存功能名，不存说过的话，只在本机。
- 没听懂或猜错的话，回复里有「反馈这句话」按钮：打开反馈页并填好原话，用户自己提交才会发出去。这是攒真实语料的来源；App 不会自动上传没听懂的话。
- 发给云端的只有：问云端的那句话、模型自己的回答、功能说明，和查询结果里登记过的字段（如电量、胎压，文字已脱敏）。在手机上就答了的原话和回答、没有登记的查询、出错的原文都不发，之后问别的、点重试也不会带上（`CloudDataTest`）。上线前要在隐私协议里写明。

## 出问题时怎么关

都是远程开关，调试面板能切换。关掉哪一个都不影响登录、授权、控车确认和问原因时只查询，`AssistantFallbackTest` 把全部组合都试过。

| 开关 | 关掉以后 |
|---|---|
| `assistant_cloud_enabled` | 不请求大模型，只用本地识别和默认卡片 |
| `assistant_cloud_cards_enabled` | 大模型只回文字；查数据的问题直接用本地默认卡片 |
| `assistant_markdown_enabled` | 正文去掉标记，显示成纯文字 |
| `unlock_notice_enabled` | 不再提醒解锁连续失败，已经显示的撤掉 |

大模型连续出错时不用手动关：熔断 `assistant_cloud` 会自动停用一会儿，退回本地。

## 联调

「我的 → 调试面板 → 助手联调」（仅调试包）：输入一句话，看由哪一步认出来（原话 / 否定 / 拆句 / 句式 / 小模型）、模型的把握、参数、风险和前置条件。只分析，不执行，也不联网。

「卡片联调」：每个卡片组件的示例，改 DSL 或数据立刻看到效果，写错的地方会列出来。示例在 `domain/genui/CardSamples.kt`，新增组件必须加一张。

「回答联调」：不接大模型，改一段回答协议看混排效果，「逐字播放」看生成过程。

代码里用 `graph.assistantUnderstanding.explain(text)`。

## 测试

`IntentModelTest`（Kotlin 推理与训练端逐句一致、每个意图都有功能、准确率下限）、`AnswerEventsTest`（乱序、重复、断流）、`AssistantHistoryTest`（停止、重试、历史、换号清理）、`CommandDiagnosisTest`（解锁诊断的每种证据、撤权、换号、恶意文字）、`AssistantFallbackTest`（各开关的组合关掉以后还能用、规则不放松）、`UnlockNoticeTest`（连续失败提醒的边界、撤回、重启、跨车和跨账号）、`PresentationTest`（同一份数据的几种展示、三个模块混排、没有云端）、`QueryOutputTest`（登记的字段和实际返回一致、两次查询互不覆盖）、`CalculatorTest`、`AnswerProtocolTest`（块的格式、损坏、任意断开）、`AssistantSessionTest`（确认、过期、身份验证、参数清洗、多步指令、云端兜底）、`DiagnosticIntentTest`（问原因时不控车；用 `support/AssistantBench` 搭真实的业务图，记下每一次写请求）。从网络到界面的完整过程、长文和性能在 androidApp 的 `AssistantStreamTest`。现有行为、能用的数据和性能测量方法见 [assistant-data](../guide/assistant-data.md)。云端的单测都用剧本代替模型，只证明协议和边界；**真实模型还没有验证过**，方法见 [assistant-data](../guide/assistant-data.md) 第 4 节。
