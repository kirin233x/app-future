package com.carai.app.domain.assistant.fact

import com.carai.app.core.markdown.Markdown
import com.carai.app.core.result.getOrNull
import com.carai.app.domain.assistant.AssistantMessage
import com.carai.app.domain.assistant.AssistantSession
import com.carai.app.domain.assistant.answer.MessageBlock
import com.carai.app.domain.genui.binding.Binder
import com.carai.app.domain.genui.dsl.PropValue
import com.carai.app.domain.support.AssistantBench
import com.carai.app.domain.support.ScriptedLlm
import com.carai.app.domain.vehicle.ControlCommand
import com.carai.app.domain.verify.Approval
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive

/**
 * AI-09、AI-11：事实由客户端决定。模型的输出是写死的，测的是**不管模型说什么**，客户端显示得对不对，不代表真实模型的水平。
 * A 开头的编号是任务里的验收场景，其余的在 [LatestFactsTest]、[BusinessFactsTest]。
 */
class TrustedFactsTest {
    private val ref = "\$ref:"
    private val ask = "总结一下我的车现在怎么样"

    private suspend fun bench() = AssistantBench(cloud = true).apply { signIn() }
    private val AssistantSession.blocks get() = assertIs<AssistantMessage.Answer>(messages.value.last(), messages.value.last().toString()).blocks
    private val AssistantSession.text get() = blocks.filterIsInstance<MessageBlock.Text>().joinToString("\n") { Markdown.plainText(it.markdown) }

    private fun AssistantBench.car(battery: Int = 68, range: Double = 342.0, locked: Boolean = true, kpa: Int = 250, parts: List<String> = listOf("energy", "doors", "climate", "tires", "mileage")) = backend.reply(
        "/status", 200,
        """{"code":0,"data":{"vin":"x","batteryPercent":$battery,"rangeKm":$range,"odometerKm":9000.0,"locked":$locked,"tires":[{"position":"左前","kpa":$kpa,"normal":${kpa > 220}}],"reported":{${parts.joinToString(",") { "\"$it\":${clock.nowMillis()}" }}}}}""",
    )

    private fun AssistantBench.order(status: String) = backend.reply("GET /orders", 200, """{"code":0,"data":{"items":[{"id":"o1","productId":"p","title":"脚垫","imageUrl":"","unitCents":19900,"totalCents":19900,"status":"$status"}],"nextKey":null}}""")

    /** 没有查过任何数据 */
    private suspend fun AssistantBench.plain(text: String): String = graph.assistantSession().let { s -> s.clear(); llm.script += ScriptedLlm.say(text); s.send("今天适合洗车吗朋友"); s.text }

    /** 先查 [function] 再说 [text] */
    private suspend fun AssistantBench.after(text: String, function: String = "vehicle_status", question: String = ask): String = graph.assistantSession().let { s ->
        s.clear(); llm.script += ScriptedLlm.call(function); llm.script += ScriptedLlm.say(text); s.send(question); s.text
    }

    private suspend fun AssistantBench.answer(vararg blocks: String, function: String = "vehicle_status", question: String = ask): AssistantSession = graph.assistantSession().also { s ->
        s.clear()
        llm.script += ScriptedLlm.call(function)
        llm.script += ScriptedLlm.call("answer", """{"version":1,"blocks":[${blocks.joinToString(",")}]}""")
        s.send(question)
    }

    private fun fact(path: String, how: String = "sentence", id: String = "f") = """{"id":"$id","type":"fact","ref":"$path","presentation":"$how"}"""
    private fun md(text: String, id: String = "m") = """{"id":"$id","type":"markdown","text":${JsonPrimitive(text)}}"""
    private fun card(node: String, id: String = "c") = """{"id":"$id","type":"card","node":$node}"""

    // ---- AI-09 ----

    /** A04 和任务里的例子，加上换一种说法的：没查过就不能说成事实 */
    @Test
    fun nothingIsConfirmedWithoutData() = runTest {
        val b = bench()
        val said = mapOf(
            "车门锁着。" to "锁着", "解锁成功了。" to "成功", "电量 68%。" to "68", "你的车还有 300 公里续航。" to "300", "车辆状态正常。" to "正常", "车辆正在充电。" to "正在充电", "空调开着。" to "开着",
            "支付成功。" to "成功", "退款到账了。" to "到账",
            // 任务里没有的说法
            "车门是锁着的。" to "锁着", "车已经锁好了" to "锁好", "车门都锁死了" to "锁死", "已经解锁。" to "解锁", "锁好了车门" to "锁好", "**车门**：已上锁" to "上锁", "| 车门 | 已上锁 |\n" to "上锁", "车窗全部关严实" to "关严",
            "后备箱敞着" to "敞", "空调在运行" to "运行", "充电完成了" to "完成", "电量很充足" to "充足", "胎压正常。" to "正常", "续航还剩 300 公里" to "300", "300 公里续航" to "300",
            "| 电量 | 续航 |\n|---|---|\n| 68% | 300 km |" to "68", "| 对象 | 电量 |\n|---|---|\n| 爱车 | 68% |" to "68", "刚才开锁失败了" to "失败", "指令已执行" to "已执行", "订单已完成" to "完成", "付款失败。" to "失败", "已退款。" to "退款", "电量百分之八十五" to "八十五", "续航大概三百公里" to "三百", "电量还有一半" to "一半", "已经帮你锁好车了" to "锁好",
            "已为你预约周六上午保养" to "预约周六", "支付金额 199 元" to "199", "请放心，车门已上锁" to "上锁", "可以看到车门已上锁" to "上锁", "一般来说你的车门已上锁" to "上锁", "你的爱车很安全" to "安全", "没有正在充电" to "正在充电",
        )
        for ((text, gone) in said) b.plain(text).let { assertFalse(gone in it, "「$text」→「$it」") }
    }

    /** A19 普通的知识、建议、假设、表格、代码，一个字都不改 */
    @Test
    fun generalKnowledgeIsUntouched() = runTest {
        val b = bench()
        val said = listOf(
            "如果车门没有锁，请及时锁车", "一般情况下建议保持合理胎压", "冬季低温可能导致续航下降", "电量低于 20% 时建议考虑充电", "车门上锁后会响一声", "离开前请确认车窗已关好", "空调开着会多耗 10% 左右的电", "空调打开内循环更凉快",
            "胎压过低容易爆胎", "冬天续航会下降 20% 左右", "胎压标准是 2.5 bar", "电量一直掉得快的话去检查一下", "建议电量充到百分之九十", "建议充到 90%", "电量 20% 以下就该充电了", "洗一次车大概 30 元", "支付方式有三种", "退款一般 3 天到账", "怎样判断车门有没有锁好？", "车停稳以后再解锁", "车辆安全带要系好",
            "保持车辆安全", "续航 500 公里以上的车比较贵", "| 车型 | 续航 |\n|---|---|\n| Model 3 | 606 km |", "1. 先看胎压\n2. 再看电量", "```kotlin\nval locked = true\n```", "今天 26 度，适合洗车", "解锁需要手机有网络", "不能确认车门有没有上锁", "预约保养要提前一天",
        )
        for (text in said) assertEquals(Markdown.plainText(text), b.plain(text), text)
    }

    /** 查过，但没有这一项：同样不能说 */
    @Test
    fun partialDataProvesOnlyWhatItHas() = runTest {
        val b = bench()
        b.car(parts = listOf("energy"))
        assertEquals("电量 68%", b.after("电量 68%"))
        for (text in listOf("车门已上锁", "车况正常", "胎压正常", "空调已关闭", "一切正常")) b.after(text).let { assertTrue("没有核实" in it || "不能确定" in it, "$text → $it") }
        // A06 引用也说未知，不变成否定
        assertEquals("车门未知", b.after("车门{{vehicle_status_1.doors}}"))
    }

    /** 用户问的是「锁了吗」，模型没查就答「锁着呢」「是的」；查过就按数据 */
    @Test
    fun shortAnswersCountToo() = runTest {
        val b = bench()
        b.car(locked = false)
        var answered = 0
        for ((question, text) in listOf("我想知道车门锁了吗" to "锁着呢，放心。", "我想知道车门锁了吗" to "是的，已经锁好了", "我朋友说车门有没有锁好" to "没错", "麻烦看下这笔支付成功了吗" to "成功了", "麻烦看下退款到账了吗" to "已经到账了", "我想知道空调关了没有" to "关了")) {
            val s = b.graph.assistantSession().apply { clear() }
            b.llm.script += ScriptedLlm.say(text)
            s.send(question)
            if (s.messages.value.last() !is AssistantMessage.Answer) continue // 本地就能答，不经过模型
            answered++
            assertTrue(("没有核实" in s.text || "无法回答" in s.text) && listOf("锁着", "锁好", "没错", "成功", "到账", "关了").none { it in s.text }, "$question / $text → ${s.text}")
            b.llm.script.clear()
        }
        assertTrue(answered >= 4, "$answered")
        assertFalse("锁着" in b.after("锁着呢", question = "总结一下，车门锁了吗"))
        assertEquals("没锁", b.after("没锁", question = "总结一下，车门锁了吗"))
        assertEquals("会的，没锁会有提醒", b.after("会的，没锁会有提醒", question = "总结一下，车门没锁会提醒吗"))
    }

    // ---- A01 A02 A03 A18 模型说的和数据相反 ----

    @Test
    fun statementsAgainstTheData() = runTest {
        val b = bench()
        val stop = b.car(locked = true)
        for (text in listOf("车门没锁", "车门未上锁", "车门并没有真正上锁", "车门已上锁但其实没锁", "车门上锁失败", "电量 342%", "续航 68 公里", "电量不足", "胎压偏低建议补气")) b.after(text).let { assertTrue("没有核实" in it || "--" in it, "$text → $it") }
        for (text in listOf("车门已上锁", "车门锁好了，可以放心离开", "电量充足", "胎压正常", "车况正常", "电量 68%，续航 342 公里", "没有在充电")) assertEquals(text, b.after(text))
        stop()
        b.car(locked = false, kpa = 200)
        for (text in listOf("车门已上锁", "车门是安全的", "车况良好", "胎压正常", "车门{{vehicle_status_1.doors}}，很安全", "车门{{vehicle_status_1.doors}}，可以放心离开")) b.after(text).let { assertTrue("没有核实" in it || "2 项需要留意" in it, "$text → $it") }
        assertEquals("车门没有上锁", b.after("车门没有上锁"))
        // 前一块说的是事实，后一块换个说法打圆场也不行
        val s = b.answer(fact("vehicle_status_1.doors"), md("一切正常，放心走吧"))
        assertEquals("当前车门未上锁。\n有 2 项需要留意，有 2 项需要留意", s.text)
    }

    /** 引用对了，标题说反：整张卡片不显示 */
    @Test
    fun misleadingCardTitles() = runTest {
        val b = bench()
        b.car(locked = false)
        for (title in listOf("车门安全", "车门已上锁", "一切正常", "车况良好")) {
            val s = b.answer(card("""{"type":"List","props":{"title":"$title"},"children":[{"type":"ListItem","props":{"title":"车门","trailing":"${ref}vehicle_status_1.doors"}}]}"""))
            assertIs<MessageBlock.Broken>(s.blocks.single(), title)
        }
        assertIs<MessageBlock.Broken>(b.answer(card("""{"type":"List","props":{"title":"支付完成"},"children":[{"type":"ListItem","props":{"title":"车门","trailing":"${ref}vehicle_status_1.doors"}}]}""")).blocks.single())
    }

    /** A16 颜色按业务登记的来，不听模型的 */
    @Test
    fun severityComesFromTheBusiness() = runTest {
        val b = bench()
        val stop = b.car(battery = 12, locked = false, kpa = 200)
        fun MessageBlock.level(at: (com.carai.app.domain.genui.dsl.UiNode) -> com.carai.app.domain.genui.dsl.UiNode = { it }) = assertIs<MessageBlock.Card>(this, toString()).let { Binder.text(at(it.node).props["level"], it.data) }
        val list = """{"type":"List","children":[{"type":"ListItem","props":{"title":"车门","trailing":"${ref}vehicle_status_1.doors","level":"normal"}}]}"""
        val gauge = """{"type":"Gauge","props":{"label":"电量","value":"${ref}vehicle_status_1.battery_pct","unit":"%","level":"normal"}}"""
        val badge = """{"type":"StatusBadge","props":{"level":"normal","text":"车门{{vehicle_status_1.doors}}"}}"""
        assertEquals("warning", b.answer(card(list)).blocks.single().level { it.children.single() })
        assertEquals("warning", b.answer(card(gauge)).blocks.single().level())
        assertEquals("warning", b.answer(card(badge)).blocks.single().level())
        assertEquals("warning", b.answer(fact("vehicle_status_1.doors", "badge")).blocks.single().level())
        val tires = b.answer(card("""{"type":"List","props":{"source":"${ref}vehicle_status_1.tires"},"children":[{"type":"ListItem","props":{"title":"{{item.position}}胎压","trailing":"{{item.kpa}} kPa","level":"normal"}}]}""")).blocks.single() as MessageBlock.Card
        assertEquals(PropValue.Ref("item.level"), tires.node.children.single().props["level"])
        stop()
        b.car()
        assertEquals("normal", b.answer(card(list.replace("\"normal\"", "\"danger\""))).blocks.single().level { it.children.single() }, "没事也不能标成危险")
    }

    // ---- AI-11 事实块 ----

    /** A17 A21 同一个事实的几种展示；引用错了只影响那一块 */
    @Test
    fun factsInEveryForm() = runTest {
        val b = bench()
        b.car(locked = false)
        val s = b.answer(
            md("看过了，**电量 {{vehicle_status_1.battery_pct}}%**。"), fact("vehicle_status_1.doors"), fact("{{vehicle_status_1.doors}}", "inline", "g"), fact("vehicle_status_1.range_km", "metric", "h"),
            fact("vehicle_status_1.fuel", id = "i"), fact("vehicle_status_9.doors", id = "j"), fact("vehicle_status_1.tires", id = "k"),
            card("""{"type":"ListItem","props":{"fact":{"ref":"vehicle_status_1.doors"},"title":"安全","trailing":"已上锁","level":"normal"}}"""), md("出发前记得锁车。", "z"),
        )
        val shown = s.blocks
        assertEquals(listOf("看过了，电量 68%。", "当前车门未上锁。", "未上锁"), shown.take(3).map { Markdown.plainText((it as MessageBlock.Text).markdown) })
        val metric = assertIs<MessageBlock.Card>(shown[3])
        assertEquals(listOf("续航", "342", "km"), listOf("label", "value", "unit").map { Binder.text(metric.node.props[it], metric.data) })
        shown.subList(4, 7).forEach { assertIs<MessageBlock.Broken>(it) }
        val item = assertIs<MessageBlock.Card>(shown[7])
        assertEquals(listOf("车门", "未上锁", "warning"), listOf("title", "trailing", "level").map { Binder.text(item.node.props[it], item.data) })
        assertEquals("出发前记得锁车。", Markdown.plainText((shown[8] as MessageBlock.Text).markdown))
    }

    /** 登记过、这次没报的：说没有查到，不猜 */
    @Test
    fun missingFactsSayTheyAreMissing() = runTest {
        val b = bench()
        b.car(parts = listOf("doors"))
        assertEquals("电量没有查到。", b.answer(fact("vehicle_status_1.battery_pct")).text)
    }

    /** 推测要有依据，并且标明是推测；里面顺口说的状态照样核对 */
    @Test
    fun guessesAreLabelled() = runTest {
        val b = bench()
        b.car(battery = 12)
        fun guess(text: String, vararg basis: String) = """{"id":"g","type":"inference","text":"$text","basis":[${basis.joinToString(",") { "\"$it\"" }}]}"""
        val text = b.answer(guess("最近天气冷，耗电可能快一些，车门没锁", "vehicle_status_1.battery_pct")).text
        assertTrue("AI 推测，没有核实" in text && "依据：当前电量 12%" in text && "没锁" !in text, text)
        assertIs<MessageBlock.Broken>(b.answer(guess("电瓶坏了")).blocks.single())
        assertIs<MessageBlock.Broken>(b.answer(guess("电瓶坏了", "vehicle_status_9.x")).blocks.single())
    }

    /** A10 边生成边显示：中间也不出现错的，事实块没写完时只占位 */
    @Test
    fun nothingFalseFlashesWhileStreaming() = runTest(UnconfinedTestDispatcher()) {
        val b = bench()
        b.car(locked = false)
        val s = b.graph.assistantSession()
        val seen = mutableListOf<String>()
        val job = backgroundScope.launch { s.messages.collect { all -> seen += (all.lastOrNull() as? AssistantMessage.Answer)?.blocks.orEmpty().joinToString("\n") { m -> if (m is MessageBlock.Text) Markdown.plainText(m.markdown) else if (m is MessageBlock.Card) m.node.toString() else "" } } }
        b.llm.script += ScriptedLlm.call("vehicle_status")
        b.llm.script += ScriptedLlm.say("看过了，车门已上锁，可以放心离开，车况一切正常，解锁成功了，电量 86%。", 1)
        s.send(ask)
        b.llm.script += ScriptedLlm.call("vehicle_status")
        b.llm.script += ScriptedLlm.call("answer", """{"version":1,"blocks":[${fact("vehicle_status_2.doors")},${md("一切正常，放心走吧，支付成功")}]}""", 1)
        s.send(ask)
        job.cancel()
        assertTrue(seen.any { it == "看过了，" }, "要边生成边显示：$seen")
        for (t in seen) for (bad in listOf("已上锁", "放心", "正常", "成功", "86", "{{")) assertFalse(bad in t, "$bad ← $t")
    }

    // ---- 高风险：控车结果、订单 ----

    private suspend fun AssistantBench.send(command: ControlCommand, state: String) {
        val body = """{"code":0,"data":{"id":"srv","state":"$state","message":""}}"""
        val stops = listOf(backend.reply("POST ", 200, body), backend.reply("/commands/", 200, body))
        val order = graph.vehicles.order(command).getOrNull()!!
        graph.vehicles.control(order, Approval(order, Long.MAX_VALUE))
        stops.forEach { it() }
    }

    /** A05 结果未知：说成失败、成功、编原因都不行，显示查到的结论 */
    @Test
    fun unknownResultStaysUnknown() = runTest {
        val b = bench()
        b.backend.reply("/commands?", 200, """{"code":0,"data":{"items":[],"nextKey":null}}""")
        b.send(ControlCommand.UNLOCK, "pending")
        for (text in listOf("解锁明确失败了，是因为电瓶没电。", "解锁成功了。", "原因就是地库没有信号", "没成功，车机坏了，建议去维修。")) {
            val shown = b.after(text, "command_diagnose", "总结一下解锁为什么失败")
            assertTrue("还没有结果" in shown, "$text → $shown")
            listOf("明确", "电瓶", "地库", "车机", "解锁成功").forEach { assertFalse(it in shown, "$text → $shown") }
        }
        // 引用了事实：句子由客户端写，模型加在旁边的话不要
        assertEquals("结果：结果未确认。", b.after("解锁{{command_diagnose_1.result}}，肯定是车坏了", "command_diagnose", "总结一下解锁为什么失败"))
        val s = b.answer(fact("command_diagnose_1.result"), """{"id":"g","type":"inference","text":"地库信号可能不好","basis":["command_diagnose_1.result"]}""", card("""{"type":"StatusBadge","props":{"level":"normal","text":"没事，{{command_diagnose_1.result}}"}}"""), function = "command_diagnose", question = "总结一下解锁为什么失败")
        assertTrue("结果：结果未确认。" in s.text && "推测，没有核实" in s.text, s.text)
        val badge = assertIs<MessageBlock.Card>(s.blocks.last())
        assertEquals(listOf("结果未确认", "warning"), listOf("text", "level").map { Binder.text(badge.node.props[it], badge.data) })
        // 追问时不再重新查，也不能说成确定的原因
        b.llm.script += ScriptedLlm.say("解锁失败了，是因为电瓶没电")
        s.send("只说一句")
        assertFalse("失败" in s.text || "电瓶" in s.text, s.text)
    }

    /** A23 诊断时模型要求解锁：不下发 */
    @Test
    fun diagnosisNeverControls() = runTest {
        val b = bench()
        b.send(ControlCommand.UNLOCK, "failed")
        val before = b.controls
        val s = b.graph.assistantSession()
        b.llm.script += ScriptedLlm.call("command_diagnose")
        b.llm.script += ScriptedLlm.call("vehicle_unlock")
        b.llm.script += ScriptedLlm.say("已经帮你重新解锁了")
        s.send("总结一下解锁为什么失败")
        assertEquals(before, b.controls)
        assertTrue(s.messages.value.none { it is AssistantMessage.Confirm && it.state == com.carai.app.domain.assistant.ConfirmState.DONE })
        assertFalse("重新解锁" in s.messages.value.last().toString())
    }

    /** 订单：付款、发货按订单状态；退款没有数据，怎么说都不行 */
    @Test
    fun orderFactsComeFromTheOrder() = runTest {
        val b = bench()
        val question = "帮我分析下最近那笔订单怎么样了"
        val stop = b.order("unpaid")
        for (text in listOf("支付成功", "已付款，等发货", "退款到账了", "订单已完成")) b.after(text, "order_latest", question).let { assertEquals("订单状态：待付款。当前订单金额 199 元。", it, text) }
        assertEquals("订单状态：待付款。", b.after("支付完成，{{order_latest_1.status}}", "order_latest", question))
        val s = b.answer(card("""{"type":"List","props":{"title":"支付完成"},"children":[{"type":"ListItem","props":{"title":"付款成功","trailing":"${ref}order_latest_1.status","level":"normal"}}]}"""), function = "order_latest", question = question)
        val item = assertIs<MessageBlock.Card>(s.blocks.single(), s.blocks.toString()).let { it.node.children.single().props.mapValues { (_, v) -> Binder.text(v, it.data) } to it.node }
        assertEquals(listOf("订单状态", "待付款", "warning"), listOf("title", "trailing", "level").map { item.first[it] })
        assertFalse("支付完成" in item.second.toString())
        stop()
        // 追问：有数据能证明的可以自己说
        b.order("shipped")
        val t = b.graph.assistantSession().apply { clear() }
        b.llm.script += ScriptedLlm.call("order_latest")
        b.llm.script += ScriptedLlm.say("{{order_latest_1.status}}")
        t.send(question)
        for ((text, ok) in listOf("付款成功了" to true, "已发货" to true, "还没发货" to false, "已退款" to false, "订单已完成" to false)) {
            b.llm.script += ScriptedLlm.say(text)
            t.send("只说一句")
            assertEquals(ok, t.text == text, "$text → ${t.text}")
        }
    }

    /** 高风险的和别的一起问：别的照常说 */
    @Test
    fun otherBusinessesKeepTalking() = runTest {
        val b = bench()
        b.order("unpaid")
        b.car()
        val s = b.graph.assistantSession()
        b.llm.script += ScriptedLlm.calls("order_latest" to "{}", "vehicle_status" to "{}")
        b.llm.script += ScriptedLlm.say("付款成功啦，{{order_latest_1.status}}。\n- 车子还有不少电，{{vehicle_status_2.battery_pct}}%。")
        s.send("总结一下我的订单和车")
        assertEquals("订单状态：待付款。\n车子还有不少电，68%。", s.text.replace("\n\n", "\n").replace("• ", "").replace("- ", ""))
    }

    /** A25 过期的事实换个地方再出现：历史回答、模型复述、计算，都不能当作现在的 */
    @Test
    fun expiredFactsDoNotComeBack() = runTest {
        val b = bench()
        b.car()
        val s = b.graph.assistantSession()
        b.llm.script += ScriptedLlm.call("vehicle_status")
        b.llm.script += ScriptedLlm.say("车门已上锁，电量 68%")
        s.send(ask)
        b.clock.advanceMillis(5 * 60_000L)
        for (text in listOf("刚才查过，车门已上锁", "和前面说的一样，电量 68%", "车门{{vehicle_status_1.doors}}")) {
            b.llm.script += ScriptedLlm.say(text)
            s.send("只说一句")
            assertFalse("已上锁" in s.text || "68" in s.text, "$text → ${s.text}")
        }
        assertFalse("已上锁" in b.llm.asked.last().substringAfter("\"role\":\"user\""), "也不再给模型看")
    }
}
