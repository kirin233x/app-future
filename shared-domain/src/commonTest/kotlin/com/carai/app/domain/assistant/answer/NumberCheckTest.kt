package com.carai.app.domain.assistant.answer

import com.carai.app.core.markdown.Markdown
import com.carai.app.domain.assistant.AssistantMessage
import com.carai.app.domain.assistant.AssistantSession
import com.carai.app.domain.genui.binding.Binder
import com.carai.app.domain.support.AssistantBench
import com.carai.app.domain.support.ScriptedLlm
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest

/** 车辆指标、金额、操作状态要和查到的那个字段对得上，不是「这个数出现过」就行。车况固定：电量 68%，续航 85 km，胎压 251 kPa，已上锁，空调关着 */
class NumberCheckTest {
    private val ref = "\$ref:"
    private val min = 60_000L

    private suspend fun bench(reportedAgo: Long = 0) = AssistantBench(cloud = true).apply {
        signIn()
        val at = clock.nowMillis() - reportedAgo
        backend.reply(
            "/status", 200,
            """{"code":0,"data":{"vin":"x","batteryPercent":68,"rangeKm":85.0,"odometerKm":9000.0,"locked":true,"tires":[{"position":"左前","kpa":251,"normal":true}],"reported":{"energy":$at,"doors":$at,"tires":$at,"mileage":$at,"climate":$at}}}""",
        )
    }

    private val AssistantSession.blocks get() = assertIs<AssistantMessage.Answer>(messages.value.last(), messages.value.last().toString()).blocks
    private val AssistantSession.text get() = assertIs<MessageBlock.Text>(blocks.single(), blocks.toString())
    private val MessageBlock.Text.plain get() = Markdown.plainText(markdown)

    /** 先查车况再回答 [text]，用直接回复和 `answer` 工具两种写法都试，结果要一样 */
    private suspend fun AssistantBench.say(text: String, question: String = "总结一下我的车现在怎么样"): MessageBlock.Text {
        val results = listOf(ScriptedLlm.say(text), ScriptedLlm.call("answer", """{"version":1,"blocks":[{"id":"a","type":"markdown","text":${kotlinx.serialization.json.JsonPrimitive(text)}}]}""")).map {
            val s = graph.assistantSession()
            llm.script += ScriptedLlm.call("vehicle_status")
            llm.script += it
            s.send(question)
            s.text
        }
        assertEquals(results[0].markdown to results[0].unchecked, results[1].markdown to results[1].unchecked, text)
        return results[0]
    }

    private suspend fun AssistantBench.refused(text: String, vararg gone: String) = say(text).let { r ->
        gone.forEach { assertFalse(it in r.plain, "「$text」→「${r.plain}」") }
        assertTrue(r.unchecked, text)
    }

    private suspend fun AssistantBench.kept(text: String, shown: String = text) = assertEquals(shown, say(text).plain, text)

    @Test
    fun valueOfAnotherField() = runTest {
        val b = bench()
        // 85 是续航，不是电量
        b.refused("电量 85%", "85")
        b.refused("现在电量还有 **85%**，可以放心开", "85")
        b.refused("| 项目 | 数值 |\n|---|---|\n| 电量 | 85% |", "85")
        b.refused("电量 {{vehicle_status_1.range_km}}", "85")
        b.refused("续航 {{vehicle_status_1.battery_pct}}", "68")
        b.refused("车内温度 68℃", "68")
        b.kept("电量 68%，续航 85 公里")
        b.kept("电量 {{vehicle_status_1.battery_pct}}%", "电量 68%")
        b.kept("电量和续航分别是 {{vehicle_status_1.battery_pct}}%、{{vehicle_status_1.range_km}} km", "电量和续航分别是 68%、85 km")
    }

    @Test
    fun rightNumberWrongUnit() = runTest {
        val b = bench()
        b.refused("电量 68 km", "68")
        b.refused("续航 85%", "85")
        // 引用的数由代码写单位，模型写错的换掉，没写的补上
        b.kept("续航 {{vehicle_status_1.range_km}}%", "续航 85 km")
        b.kept("左前胎压 {{vehicle_status_1.tires[0].kpa}}", "左前胎压 251 kPa")
        b.kept("续航 {{vehicle_status_1.range_km}} 公里", "续航 85 公里")
    }

    /** 换几种写法：小标题、冒号换行、表头、千分位、名称在后面、加粗、换个叫法 */
    @Test
    fun otherWaysToWriteIt() = runTest {
        val b = bench()
        b.refused("## 电量\n85%", "85")
        b.refused("电量：\n- 85%", "85")
        b.refused("| 电量 | 续航 |\n|---|---|\n| 85% | 68 km |", "85", "68")
        b.refused("| 电量 | 续航 |\n|---|---|\n| {{vehicle_status_1.battery_pct}} | 68 km |", "68 km")
        b.refused("总里程 8,500 公里", "8,500", "500")
        b.refused("85% 的电量够用了", "85")
        b.refused("还能跑 68 公里", "68")
        b.refused("电量为85", "85")
        b.refused("你的胎压 2.1 bar", "2.1")
        b.kept("总里程 9,000 公里")
        b.kept("电量为68，还能跑 85 km")
        b.kept("**电量**：68%\n**续航**：85 km", "电量：68%\n续航：85 km")
        b.kept("电量 68%，按这个电量充电 30 分钟就够，建议充到 90%")
        b.kept("100 公里大约用 15 度电")
    }

    @Test
    fun missingValueIsNotFilledIn() = runTest {
        val b = bench()
        b.refused("充电量 68 度", "68")
        b.refused("这周花费 30 元", "30")
        assertTrue(Binder.MISSING in b.say("上周里程 {{trip_summary_9.distance_km}}").plain)
    }

    @Test
    fun statesMustMatch() = runTest {
        val b = bench()
        listOf("车门没锁", "车门没有上锁", "空调开着", "车窗还开着", "解锁成功了", "车还没上锁", "空调运行中", "正在充电", "后备箱没关好", "刚才解锁失败了").forEach { b.refused(it, it.takeLast(3)) }
        listOf("车门已经锁好了", "车门已上锁", "空调没开", "空调已关闭", "如果车门没锁，记得锁上", "车门上锁后会响一声", "空调没有在运行", "现在没有在充电", "车停好了，车门锁着", "离开前请确认车窗已关好", "不确定解锁有没有成功").forEach { b.kept(it) }
        b.kept("车门{{vehicle_status_1.doors}}", "车门已上锁")
        b.refused("车窗{{vehicle_status_1.doors}}", "已上锁")
    }

    /** 上一轮的数据还在就能用，换个字段照样不行 */
    @Test
    fun acrossTurns() = runTest {
        val b = bench()
        val s = b.graph.assistantSession()
        suspend fun then(text: String): String { b.llm.script += ScriptedLlm.say(text); s.send("只说一句"); return s.text.plain }
        b.llm.script += ScriptedLlm.call("vehicle_status")
        b.llm.script += ScriptedLlm.say("好的")
        s.send("总结一下我的车现在怎么样")
        assertEquals("电量 68%", then("电量 68%"))
        assertEquals("电量 --", then("电量 85%"))
        b.clock.advanceMillis(5 * min)
        assertEquals("现在电量 --", then("现在电量 68%"), "过期以后不能当作现在的")
        assertFalse("已上锁" in then("车门现在已上锁"))
    }

    /** 合计、相减的结果可以写 */
    @Test
    fun calculatedResults() = runTest {
        val b = bench()
        val s = b.graph.assistantSession()
        b.llm.script += ScriptedLlm.calls("trip_summary" to """{"range":"this_week"}""", "trip_summary" to """{"range":"last_week"}""", "calculate" to """{"op":"subtract","a":"trip_summary_1.distance_km","b":"trip_summary_2.distance_km"}""")
        b.llm.script += ScriptedLlm.say("里程{{calculate_3.direction}} {{calculate_3.abs}}")
        s.send("这两段时间有什么不一样")
        val shown = s.text
        assertTrue(shown.plain.endsWith(" km") && !shown.unchecked, shown.toString())
        val diff = Regex("[\\d.]+").find(shown.plain)!!.value
        b.llm.script += ScriptedLlm.say("里程差了 $diff 公里")
        s.send("只说一句")
        assertEquals("里程差了 $diff 公里", s.text.plain)
        assertFalse(s.text.unchecked)
    }

    /** 金额：别的金额、别的单位的数都不能拿来当花费 */
    @Test
    fun money() = runTest {
        val b = bench()
        val s = b.graph.assistantSession()
        b.llm.script += ScriptedLlm.call("charging_cost")
        b.llm.script += ScriptedLlm.say("花费 {{charging_cost_1.cost_yuan}}，充了 {{charging_cost_1.times}} 次")
        s.send("总结一下这个月的充电")
        val (cost, times) = Regex("[\\d.]+").findAll(s.text.plain).map { it.value }.toList()
        for ((text, ok) in listOf("充电花了 $cost 元" to true, "充电花了 $times 元" to false, "一共 ${times}9 元" to false, "保养一般要 500 元" to true)) {
            b.llm.script += ScriptedLlm.say(text)
            s.send("只说一句")
            assertEquals(ok, s.text.plain == text, "$text → ${s.text.plain}")
        }
    }

    /** 没有查询时回答常识、写步骤，原样显示 */
    @Test
    fun ordinaryAnswersAreFree() = runTest {
        val b = bench()
        val s = b.graph.assistantSession()
        for (text in listOf("胎压一般在 230 到 250 kPa", "1. 先看胎压\n2. 再看电量\n3. 电量低于 20% 就去充电", "车内温度 26 度比较舒服", "空调开着会多耗 10% 左右的电", "请先锁好车门")) {
            b.llm.script += ScriptedLlm.say(text)
            s.send("今天适合洗车吗朋友")
            assertEquals(Markdown.plainText(text), s.text.plain)
        }
        b.kept("1. 先看胎压\n2. 电量低于 20% 就去充电")
        b.llm.script += ScriptedLlm.say("你的车现在电量 85%")
        s.send("今天适合洗车吗朋友")
        assertFalse("85" in s.text.plain, "没查过就说现在的情况")
    }

    /** 不是刚上报的，由代码写明时间 */
    @Test
    fun staleReportsCarryTheirTime() = runTest {
        val b = bench(reportedAgo = 60 * min)
        assertTrue("上报" in b.say("电量 {{vehicle_status_1.battery_pct}}%").plain)
        b.refused("电量 68%", "68")
        b.refused("车门已上锁", "已上锁")
    }

    /** 边生成边显示时，没核实的一个字也不出现 */
    @Test
    fun nothingWrongIsShownWhileStreaming() = runTest(UnconfinedTestDispatcher()) {
        val b = bench()
        val s = b.graph.assistantSession()
        val seen = mutableListOf<String>()
        val job = backgroundScope.launch { s.messages.collect { all -> seen += all.map { m -> (m as? AssistantMessage.Answer)?.blocks.orEmpty().filterIsInstance<MessageBlock.Text>().joinToString { it.plain } } } }
        for (reply in listOf<(String) -> String>({ ScriptedLlm.say(it, 1) }, { ScriptedLlm.call("answer", """{"version":1,"blocks":[{"id":"a","type":"markdown","text":"$it"}]}""", 1) })) {
            seen.clear()
            b.llm.script += ScriptedLlm.call("vehicle_status")
            b.llm.script += reply("看过了，电量 85%，车门没锁，续航 {{vehicle_status_1.range_km}}%，都正常")
            s.send("总结一下我的车现在怎么样")
            assertTrue(seen.any { it.startsWith("看过了") && "正常" !in it }, "要边生成边显示")
            seen.forEach { t -> listOf("85%", "电量 8", "没锁", "{{").forEach { assertFalse(it in t, t) } }
            assertEquals("看过了，电量 --，车门（没有核实），续航 85 km，都正常", s.text.plain)
        }
        job.cancel()
        // 关掉再打开看到的也一样
        assertEquals("看过了，电量 --，车门（没有核实），续航 85 km，都正常", (b.graph.assistantSession().messages.value.last { it is AssistantMessage.Answer } as AssistantMessage.Answer).blocks.filterIsInstance<MessageBlock.Text>().single().plain)
    }

    /** 卡片上的名称、单位和引用的字段也要对得上 */
    @Test
    fun cardsAreCheckedToo() = runTest {
        val b = bench()
        suspend fun card(node: String): MessageBlock {
            val s = b.graph.assistantSession()
            b.llm.script += ScriptedLlm.call("vehicle_status")
            b.llm.script += ScriptedLlm.call("answer", """{"version":1,"blocks":[{"id":"a","type":"card","node":$node}]}""")
            s.send("总结一下我的车现在怎么样")
            return s.blocks.single()
        }
        fun metric(label: String, field: String, unit: String) = """{"type":"Metric","props":{"label":"$label","value":"${ref}vehicle_status_1.$field","unit":"$unit"}}"""
        assertIs<MessageBlock.Broken>(card(metric("电量", "range_km", "%")))
        assertIs<MessageBlock.Broken>(card("""{"type":"List","children":[{"type":"ListItem","props":{"title":"车门","trailing":"没有上锁"}}]}"""))
        assertIs<MessageBlock.Broken>(card("""{"type":"List","children":[{"type":"ListItem","props":{"title":"电量","trailing":"{{vehicle_status_1.range_km}} km"}}]}"""))
        val fixed = assertIs<MessageBlock.Card>(card(metric("续航", "range_km", "%")))
        assertEquals("km", Binder.text(fixed.node.props["unit"], fixed.data))
        assertIs<MessageBlock.Card>(card(metric("电量", "battery_pct", "%")))
        assertIs<MessageBlock.Card>(card("""{"type":"List","props":{"source":"${ref}vehicle_status_1.tires"},"children":[{"type":"ListItem","props":{"title":"{{item.position}}胎压","trailing":"{{item.kpa}} kPa"}}]}"""))
        assertIs<MessageBlock.Broken>(card("""{"type":"List","props":{"source":"${ref}vehicle_status_1.tires"},"children":[{"type":"ListItem","props":{"title":"电量","trailing":"{{item.kpa}}"}}]}"""))
    }
}
