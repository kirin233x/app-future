package com.carai.app.domain.assistant

import com.carai.app.core.CoreGraph
import com.carai.app.core.markdown.Markdown
import com.carai.app.core.result.getOrNull
import com.carai.app.domain.AppConfig
import com.carai.app.domain.AppGraph
import com.carai.app.domain.assistant.answer.MessageBlock
import com.carai.app.domain.assistant.answer.blocks
import com.carai.app.domain.assistant.understand.Presentation
import com.carai.app.domain.genui.binding.Binder
import com.carai.app.domain.support.AssistantBench
import com.carai.app.domain.support.ScriptedLlm
import com.carai.app.domain.trip.TripRange
import com.carai.app.domain.trip.TripSummaries
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

/**
 * 同一份行程数据，几种问法、几种展示（M10 样例 C）。模型的回答是剧本，
 * 这里证明的是：该交给云端的会交给云端、数据是真的、协议和边界对；**不能说明模型自己会选**，那要用真实模型盲测。
 */
class PresentationTest {
    private val ref = "\$ref:"
    private fun md(id: String, text: String) = """{"id":"$id","type":"markdown","text":"$text"}"""
    private fun card(id: String, node: String) = """{"id":"$id","type":"card","node":$node}"""
    private fun answer(vararg blocks: String) = ScriptedLlm.call("answer", """{"version":1,"blocks":[${blocks.joinToString(",")}]}""")
    private suspend fun AssistantBench.trips(range: TripRange) = TripSummaries(graph.car.tripRepository, graph.vehicles, clock).of(range).getOrNull()!!
    private val AssistantSession.last get() = messages.value.last()
    private val AssistantSession.blocks get() = assertIs<AssistantMessage.Answer>(last, last.toString()).blocks
    private fun MessageBlock.plain() = Markdown.plainText(assertIs<MessageBlock.Text>(this).markdown)
    private fun MessageBlock.number(prop: String = "value") = assertIs<MessageBlock.Card>(this).let { c -> Binder.number(c.node.props[prop], c.data) }

    @Test
    fun sameDataShownInFiveWays() = runTest {
        val b = AssistantBench(cloud = true).apply { signIn() }
        val s = b.graph.assistantSession()
        val week = b.trips(TripRange.THIS_WEEK).distanceKm
        val last = b.trips(TripRange.LAST_WEEK).distanceKm

        // 只问一个数：本地就能答，不请求模型
        s.send("今天开了多少公里")
        assertTrue(b.llm.asked.isEmpty(), "简单问题走本地")
        assertTrue(assertIs<MessageBlock.Text>(s.last.blocks.first()).markdown.startsWith("今天"))

        // 趋势：折线图，点都来自数据
        b.llm.script += ScriptedLlm.call("trip_summary", """{"range":"last_7_days"}""")
        b.llm.script += answer(card("a", """{"type":"Chart","props":{"source":"${ref}trip_summary_2.days","label":"${ref}item.label","value":"${ref}item.distance_km","variant":"line"}}"""))
        s.send("近七天开车里程的趋势")
        val chart = assertIs<MessageBlock.Card>(s.blocks.single())
        assertEquals("line", chart.node.enumProp("variant"))
        assertEquals(b.trips(TripRange.LAST_7_DAYS).days.map { Binder.formatNumber(it.distanceKm) }, Binder.points(chart.node.props["source"], chart.node.props["label"], chart.node.props["value"], chart.data).map { it.second?.let(Binder::formatNumber) })

        // 对比：两次查询 + 计算 + 表格
        b.llm.script += ScriptedLlm.calls("trip_summary" to """{"range":"this_week"}""", "trip_summary" to """{"range":"last_week"}""", "calculate" to """{"op":"subtract","a":"trip_summary_3.distance_km","b":"trip_summary_4.distance_km"}""")
        b.llm.script += answer(card("a", """{"type":"Table","props":{"a":"这周","b":"上周"},"children":[{"type":"TableRow","props":{"label":"里程","a":"{{trip_summary_3.distance_km}}","b":"{{trip_summary_4.distance_km}}"}}]}"""), md("b", "{{calculate_5.direction}}了 {{calculate_5.abs}} 公里"))
        s.send("这周和上周开车的里程对比一下")
        val row = assertIs<MessageBlock.Card>(s.blocks[0]).let { t -> listOf("a", "b").map { Binder.text(t.node.children.single().props[it], t.data) } }
        assertEquals(listOf(week, last).map { Binder.formatNumber(kotlin.math.round(it * 10) / 10) }, row)
        assertTrue((if (week > last) "增加" else "减少") in s.blocks[1].plain())

        // 总结并推荐：摘要、指标、图表、建议混排
        b.llm.script += answer(
            md("a", "**这周**开了 {{trip_summary_3.trips}} 次"), card("b", """{"type":"Metric","props":{"label":"里程","value":"${ref}trip_summary_3.distance_km","unit":"km"}}"""),
            card("c", """{"type":"Chart","props":{"source":"${ref}trip_summary_3.days","label":"${ref}item.label","value":"${ref}item.distance_km"}}"""), md("d", "- 出发前看一下胎压"),
        )
        s.send("总结一下这周的开车情况，再给点建议")
        assertEquals(listOf("a", "b", "c", "d"), s.blocks.map { it.id })
        assertEquals(week, assertNotNull(s.blocks[1].number()), 0.05)

        // 追问只要一句：不给模型卡片，上一轮的数据还能引用
        b.llm.script += ScriptedLlm.say("这周一共 {{trip_summary_3.distance_km}} 公里")
        s.send("只说一句")
        val asked = b.llm.asked.last()
        assertFalse("\"name\":\"answer\"" in asked, "这次不给模型卡片工具")
        assertFalse("可用组件" in asked)
        assertTrue("trip_summary_3" in asked, "上一轮的数据要带上")
        assertEquals(week, Regex("[\\d.]+").find(s.blocks.single().plain())!!.value.toDouble(), 0.05)
        assertTrue(b.llm.script.isEmpty())
        assertEquals(0, b.writes.size)
    }

    /** 一次问三样，三个业务模块的数据放进一条回答 */
    @Test
    fun threeModulesInOneAnswer() = runTest {
        val b = AssistantBench(cloud = true).apply { signIn() }
        b.llm.script += ScriptedLlm.calls("vehicle_status" to "{}", "coupon_query" to "{}", "charging_search" to "{}")
        b.llm.script += answer(
            md("a", "电量 {{vehicle_status_1.battery_pct}}%"),
            card("b", """{"type":"List","props":{"source":"${ref}charging_search_3.stations"},"children":[{"type":"ListItem","props":{"title":"{{item.name}}","trailing":"{{item.free}}"}}]}"""),
            md("c", "有券可以用：{{coupon_query_2.items[0].title}}"),
        )
        val s = b.graph.assistantSession()
        s.send("总结一下我出门充电要准备什么，能省钱就更好")
        assertEquals(b.graph.vehicles.refreshStatus().getOrNull()!!.batteryPercent.toString(), Regex("\\d+").find(s.blocks[0].plain())!!.value)
        assertTrue(assertIs<MessageBlock.Card>(s.blocks[1]).let { Binder.array(it.node.props["source"], it.data) }!!.isNotEmpty())
        assertFalse(Binder.MISSING in s.blocks[2].plain())
    }

    /** 没有云端时，同样的问法给本地的默认卡片，不是报错 */
    @Test
    fun offlineStillAnswers() = runTest {
        val b = AssistantBench().apply { signIn() }
        val s = b.graph.assistantSession()
        s.send("总结一下我的车现在怎么样")
        assertIs<AssistantMessage.Card>(s.last)
        assertTrue(b.llm.asked.isEmpty())
    }

    /** 云端出错时退回本地认出来的查询 */
    @Test
    fun cloudFailureFallsBackToTheLocalCard() = runTest {
        val b = AssistantBench(cloud = true).apply { signIn() }
        b.llm.script += "data: not json\n\n"
        val s = b.graph.assistantSession()
        s.send("总结一下我的车现在怎么样")
        assertIs<AssistantMessage.Card>(s.last)
    }

    /** 本地答过的，接着追问也接得上 */
    @Test
    fun followUpKnowsWhatWasAnsweredLocally() = runTest {
        val b = AssistantBench(cloud = true).apply { signIn() }
        val s = b.graph.assistantSession()
        s.send("上周开了多少公里")
        b.llm.script += ScriptedLlm.say("{{trip_summary_1.distance_km}} 公里")
        s.send("只说一句")
        assertEquals(b.trips(TripRange.LAST_WEEK).distanceKm, s.blocks.single().plain().substringBefore(' ').toDouble(), 0.05)
        s.clear()
        b.llm.script += ScriptedLlm.say("{{trip_summary_1.distance_km}} 公里")
        s.send("只说一句")
        assertTrue(s.blocks.single().plain().startsWith(Binder.MISSING), "清空以后不能再引用")
        assertFalse("上周开了" in b.llm.asked.last())
    }

    /** 模型自己写的数字要提示核对；引用的、用户说过的、序号不算 */
    @Test
    fun invisibleNumbersAreFlagged() = runTest {
        val b = AssistantBench(cloud = true).apply { signIn() }
        val s = b.graph.assistantSession()
        suspend fun unchecked(text: String): Boolean {
            b.llm.script += ScriptedLlm.call("vehicle_status")
            b.llm.script += ScriptedLlm.say(text)
            s.send("总结一下我的车现在怎么样，和 90 比")
            return assertIs<MessageBlock.Text>(s.blocks.single()).unchecked
        }
        assertTrue(unchecked("里程大约 9876.5 公里"))
        assertFalse(unchecked("1. 电量 {{vehicle_status_2.battery_pct}}%\n2. 离 90 还差一些"))
    }

    /** 长列表只给模型看开头，画图时引用整个数组 */
    @Test
    fun longResultsAreTrimmedForTheModel() = runTest {
        val b = AssistantBench(cloud = true).apply { signIn() }
        b.llm.script += ScriptedLlm.call("driving_report", """{"period":"month"}""")
        b.llm.script += answer(card("a", """{"type":"Chart","props":{"source":"${ref}driving_report_1.days","label":"${ref}item.label","value":"${ref}item.distance_km"}}"""))
        val s = b.graph.assistantSession()
        s.send("画一张这个月里程的图表")
        val points = assertIs<MessageBlock.Card>(s.blocks.single()).let { Binder.points(it.node.props["source"], it.node.props["label"], it.node.props["value"], it.data) }
        val given = b.llm.asked.last().split("distance_km\\\":").size - 1
        assertTrue(points.isNotEmpty() && given <= 12, "图上 ${points.size} 个点，给了模型 $given 个")
    }

    @Test
    fun whichQuestionsWantComposing() {
        listOf("只说一句", "一句话告诉我", "不要图表", "简单说说").forEach { assertEquals(Presentation.BRIEF, Presentation.of(it), it) }
        listOf("总结一下", "和上周对比", "近七天的趋势", "用表格列出来", "画个图看看", "给点建议").forEach { assertEquals(Presentation.COMPOSED, Presentation.of(it), it) }
        // 登记过的查询原话都是简单问题，走本地快路径
        AppGraph(CoreGraph.forTest(), AppConfig()).assistant.functions.filter { it.risk == FunctionRisk.QUERY }
            .flatMap { it.examples + it.sayings.keys }.forEach { assertNull(Presentation.of(it), it) }
    }
}
