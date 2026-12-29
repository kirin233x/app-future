package com.carai.app.domain.assistant

import com.carai.app.domain.genui.binding.Binder
import com.carai.app.domain.genui.binding.DataContext
import com.carai.app.domain.support.AssistantBench
import com.carai.app.domain.support.ScriptedLlm
import com.carai.app.domain.assistant.answer.MessageBlock
import com.carai.app.domain.assistant.answer.blocks
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json

class QueryOutputTest {
    private val output = QueryOutput("测试", "测试", null, number("km", "里程", "km"), text("name", "名称"), flag("more", "还有没有"), number("days[].km", "里程", "km"), text("alerts[]", "提醒"))

    /** 没登记的字段、类型不对的值都不交给大模型；空列表保留，缺的不补 0 */
    @Test
    fun onlyDeclaredFieldsAreGiven() {
        val r = output.only(Json.decodeFromString("""{"km":"12","name":"a","vin":"LSV123","more":false,"owner":{"phone":"138"},"days":[{"km":1,"lat":22.5},{"km":null}],"alerts":["胎压低"]}"""))
        assertEquals(Json.parseToJsonElement("""{"name":"a","more":false,"days":[{"km":1}],"alerts":["胎压低"]}"""), r)
        assertEquals(Json.parseToJsonElement("""{"days":[]}"""), output.only(Json.decodeFromString("""{"days":[]}""")))
    }

    /** 每个登记了字段的查询，用真实的业务代码跑一次：返回的字段都登记过，登记的数值字段都拿得到 */
    @Test
    fun declarationsMatchWhatTheFunctionsReturn() = runTest {
        val b = AssistantBench().apply { signIn() }
        val declared = b.graph.assistant.functions.filter { it.output != null }
        assertTrue(declared.size >= 8, declared.joinToString { it.name })
        for (f in declared) {
            val args = mapOf("trip_summary" to mapOf("range" to "last_7_days"), "command_diagnose" to mapOf("about" to "ac"))[f.name].orEmpty()
            val reply = f.execute(FunctionCall(f.name, args))
            val data = assertNotNull(reply.data, "${f.name}：${reply.text}")
            val given = f.output!!.only(data)
            val ctx = DataContext().with("r", given)
            f.output!!.fields.filter { it.path !in OPTIONAL }.forEach { assertNotNull(ctx.resolve("r." + it.path.replace("[]", "[0]")), "${f.name}.${it.path}") }
            // 默认卡片用到的字段，换了名字要一起改
            (reply as? AssistantReply.Card)?.let { card ->
                val data = DataContext().with(card.dataKey, card.data)
                Regex("[a-z_]+\\.[\\w.\\[\\]]+").findAll(card.dsl).map { it.value }.filter { it.startsWith(card.dataKey + ".") }.forEach { path -> assertNotNull(data.resolve(path), "${f.name}：$path") }
            }
        }
        assertEquals(0, b.writes.size, "查询不能有写请求：${b.writes}")
    }

    /** 同一个功能查两次，两份数据互不覆盖；差值由代码算 */
    @Test
    fun twoCallsAreKeptApart() = runTest {
        val b = AssistantBench(cloud = true).apply { signIn() }
        b.llm.script += ScriptedLlm.calls("trip_summary" to """{"range":"this_week"}""", "trip_summary" to """{"range":"last_week"}""", "calculate" to """{"op":"subtract","a":"trip_summary_1.distance_km","b":"trip_summary_2.distance_km"}""")
        b.llm.script += ScriptedLlm.say("这周 {{trip_summary_1.distance_km}}，上周 {{trip_summary_2.distance_km}}，{{calculate_3.direction}} {{calculate_3.abs}}")
        val s = b.graph.assistantSession()
        s.send("这两段时间有什么不一样")
        val text = assertIs<MessageBlock.Text>(assertIs<AssistantMessage.Answer>(s.messages.value.last()).blocks.single()).markdown
        val (now, before, diff) = Regex("[\\d.]+").findAll(text).map { it.value.toDouble() }.toList()
        assertTrue(now > 0 && before > 0 && now != before, text)
        assertEquals(now - before, if ("增加" in text) diff else -diff, 0.05, text)
        assertTrue("\\\"ref\\\":\\\"trip_summary_2\\\"" in b.llm.asked.last(), "要告诉模型引用时用的名字")
    }

    /** 业务模块登记的组件，模型直接就能用，不用改会话和提示词 */
    @Test
    fun moduleCardsReachTheModel() = runTest {
        val b = AssistantBench(cloud = true).apply { signIn() }
        b.llm.script += ScriptedLlm.call("vehicle_status")
        b.llm.script += ScriptedLlm.call("answer", """{"version":1,"blocks":[{"id":"a","type":"card","node":{"type":"TireBoard","props":{"source":"${'$'}ref:vehicle_status_1.tires"}}}]}""")
        val s = b.graph.assistantSession()
        s.send("这两段时间有什么不一样")
        assertTrue("- TireBoard：" in b.llm.asked.first(), "提示词自动带上")
        assertTrue("- VehicleControlPanel" !in b.llm.asked.first(), "控车面板不给模型")
        val card = assertIs<MessageBlock.Card>(assertIs<AssistantMessage.Answer>(s.messages.value.last()).blocks.single())
        assertEquals("TireBoard", card.node.type)
        assertEquals(4, assertNotNull(Binder.array(card.node.props["source"], card.data)).size)
    }

    private companion object {
        /** 样例数据里没有、但真实情况会有的 */
        val OPTIONAL = setOf("cause", "gaps[]", "alerts[]", "saved_yuan", "not_live[]", "note", "reported_energy", "reported_mileage", "reported_climate", "reported_tires")
    }
}
