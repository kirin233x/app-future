package com.carai.app.domain.assistant

import com.carai.app.domain.assistant.answer.MessageBlock
import com.carai.app.domain.assistant.answer.blocks
import com.carai.app.domain.genui.binding.Binder
import com.carai.app.domain.support.AssistantBench
import com.carai.app.domain.support.ScriptedLlm
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** 哪些内容能发给云端：检查假模型实际收到的完整请求 */
class CloudDataTest {
    private val ref = "\$ref:"
    private suspend fun bench() = AssistantBench(cloud = true).apply { signIn() }
    private val AssistantSession.last get() = messages.value.last()
    private val AssistantSession.blocks get() = assertIs<AssistantMessage.Answer>(last, last.toString()).blocks
    private val AssistantSession.text get() = assertIs<MessageBlock.Text>(blocks.single()).markdown

    /** 四种来源各放一个标记：手机上问的话、消息标题、没登记的字段、服务端的错误原文 */
    private fun AssistantBench.taint() {
        backend.reply("GET /messages?", 200, """{"code":0,"data":{"items":[{"id":"m","type":"comment","title":"标记标题","content":"标记正文","read":false,"createdAtMillis":${clock.nowMillis()}}],"nextKey":null}}""")
        backend.reply("GET /user/coupons", 200, """{"code":500,"message":"标记错误","data":null}""")
        backend.reply("/commands?", 200, """{"code":0,"data":{"items":[{"id":"标记编号","command":"unlock","state":"failed","operator":"标记操作人","message":"标记说明","createdAtMillis":${clock.nowMillis() - 60_000}}],"nextKey":null}}""")
    }

    private val comments = FunctionCall("message_unread", mapOf("category" to "评论"))

    /** 在手机上答过的，之后问别的、重试、再问，都不会带给云端 */
    @Test
    fun localAnswersStayOnThePhone() = runTest {
        val b = bench().apply { taint() }
        val s = b.graph.assistantSession()
        s.act(comments, "标记问题一")
        assertTrue("标记标题" in assertIs<AssistantMessage.Reply>(s.last).text, "手机上要完整显示")
        s.act(FunctionCall("command_diagnose", mapOf("about" to "unlock")), "标记问题二")
        assertTrue("标记说明" in assertIs<AssistantMessage.Card>(s.last).data.resolve("diagnosis").toString())
        s.act(FunctionCall("coupon_query"), "标记问题三")
        assertTrue("标记错误" in assertIs<AssistantMessage.Reply>(s.last).text)
        s.act(FunctionCall("trip_summary", mapOf("range" to "last_week")), "标记问题四")

        b.llm.script += ScriptedLlm.call("answer", """{"version":1,"blocks":[{"id":"a","type":"markdown","text":"可以洗车"},{"id":"b","type":"nope"}]}""")
        s.send("今天适合洗车吗朋友")
        b.llm.script += ScriptedLlm.say("补上了")
        s.retry(s.last.id)
        b.llm.script += ScriptedLlm.say("好的")
        s.send("那明天呢朋友")
        assertEquals(3, b.llm.asked.size)
        b.llm.asked.forEach { assertFalse("标记" in it, it) }
        assertTrue("trip_summary_" in b.llm.asked.last(), "登记过的字段还能接着用")
    }

    /** 模型自己查的也一样：只给登记过的字段，出错只说查不到 */
    @Test
    fun cloudQueriesReturnOnlyDeclaredFields() = runTest {
        val b = bench().apply { taint() }
        val s = b.graph.assistantSession()
        b.llm.script += ScriptedLlm.calls("message_unread" to """{"category":"评论"}""", "coupon_query" to "{}", "command_diagnose" to """{"about":"unlock"}""", "trip_summary" to """{"range":"last_week"}""")
        b.llm.script += ScriptedLlm.say("查好了")
        s.send("这两段时间有什么不一样")
        b.llm.script += ScriptedLlm.say("好的")
        s.send("那明天呢朋友")
        assertEquals(3, b.llm.asked.size)
        b.llm.asked.forEach { assertFalse("标记" in it, it) }
        assertTrue("cause_known" in b.llm.asked[1] && "distance_km" in b.llm.asked[1])
    }

    /** 模型要查只在手机上显示的内容：交给手机显示，内容不回传 */
    @Test
    fun localOnlyQueriesAreShownOnThePhone() = runTest {
        val b = bench().apply { taint() }
        val s = b.graph.assistantSession()
        b.llm.script += ScriptedLlm.call("message_unread", """{"category":"评论"}""")
        s.send("这两段时间有什么不一样")
        assertTrue("标记标题" in assertIs<AssistantMessage.Reply>(s.last).text, s.last.toString())
        b.llm.script += ScriptedLlm.say("好的")
        s.send("那明天呢朋友")
        b.llm.asked.forEach { assertFalse("标记" in it, it) }
    }

    /** 登记过的文字里夹着电话，也要脱敏 */
    @Test
    fun phoneNumbersInDeclaredTextAreMasked() {
        val out = QueryOutput("测试", "测试", null, text("line", "动态")).give(AssistantReply.Text("派送员 13812345678", data = buildJsonObject { put("line", "派送员 13812345678") }), "现在")
        assertFalse("13812345678" in out.toString(), out.toString())
        assertTrue("派送员" in out.toString())
    }

    /** 没登记能给什么的查询，默认只在手机上 */
    @Test
    fun undeclaredMeansLocalOnly() = runTest {
        val b = bench()
        val local = b.graph.assistant.functions.filter { it.risk == FunctionRisk.QUERY && it.output == null }
        assertTrue(local.any { it.name == "message_unread" } && local.any { it.name == "sender_blocked" }, local.joinToString { it.name })
        val s = b.graph.assistantSession()
        s.act(FunctionCall("order_latest"), "查订单")
        val shown = assertIs<AssistantMessage.Reply>(s.last).text
        b.llm.script += ScriptedLlm.say("好的")
        s.send("今天适合洗车吗朋友")
        assertFalse(shown.substringAfter('「').substringBefore('」') in b.llm.asked.single(), shown)
    }

    /** 正例：手机上查过的行程，追问时能引用、能画图 */
    @Test
    fun declaredFieldsStillWorkForFollowUps() = runTest {
        val b = bench()
        val s = b.graph.assistantSession()
        s.send("上周开了多少公里")
        b.llm.script += ScriptedLlm.call("answer", """{"version":1,"blocks":[{"id":"a","type":"card","node":{"type":"Chart","props":{"source":"${ref}trip_summary_1.days","label":"${ref}item.label","value":"${ref}item.distance_km"}}}]}""")
        s.send("用图表画出来")
        val chart = assertIs<MessageBlock.Card>(s.blocks.single())
        assertEquals(7, Binder.points(chart.node.props["source"], chart.node.props["label"], chart.node.props["value"], chart.data).count { it.second != null })
        b.llm.script += ScriptedLlm.say("{{trip_summary_1.distance_km}}")
        s.send("只说一句")
        assertTrue(s.text.any { it.isDigit() }, s.text)
    }
}
