package com.carai.app.domain.assistant

import com.carai.app.core.storage.InMemoryKeyValueStoreFactory
import com.carai.app.core.storage.AccountStores
import com.carai.app.core.CoreGraph
import com.carai.app.core.net.CircuitBreakers
import com.carai.app.core.net.HttpClient
import com.carai.app.core.net.HttpConfig
import com.carai.app.core.net.HttpEngine
import com.carai.app.core.net.HttpMethod
import com.carai.app.core.net.HttpRequest
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.router.RouteRequirement
import com.carai.app.core.time.FixedClock
import com.carai.app.domain.assistant.answer.MessageBlock
import com.carai.app.domain.assistant.understand.IntentModel
import com.carai.app.domain.assistant.understand.LocalUnderstanding
import com.carai.app.domain.assistant.understand.Understanding
import com.carai.app.domain.genui.agent.LlmClient
import com.carai.app.domain.genui.agent.LlmConfig
import com.carai.app.domain.router.LoginRequired
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import kotlinx.serialization.json.JsonObject
import com.carai.app.core.net.HttpResponse
import com.carai.app.core.result.map
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import com.carai.app.domain.verify.Approval
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.awaitCancellation

class AssistantSessionTest {
    private val ran = mutableListOf<FunctionCall>()
    private val opened = mutableListOf<String>()
    private var allowed = true
    private var auth: AppResult<Unit> = AppResult.Success(Unit)
    private var authCount = 0
    private var undone = 0
    private val clock = FixedClock(Instant.fromEpochMilliseconds(1_000_000))
    private var intent = Understanding(null, 1f)

    private val registry = AssistantRegistry().apply {
        register(object : AssistantSkill {
            override val id = "test"
            override val group = SkillGroup.VEHICLE
            override val functions = listOf(
                fn("light_on", FunctionRisk.LOW, "开灯") { AssistantReply.Text("灯开了") },
                fn("unlock", FunctionRisk.HIGH, "开锁", setOf(LoginRequired)) { AssistantReply.Text("已解锁") },
                fn("info", FunctionRisk.QUERY, "看信息", output = QueryOutput("测试", "测试", null, text("x", "内容"))) {
                    AssistantReply.Card("信息", "info", JsonObject(mapOf("x" to JsonPrimitive("甲"))), """{"type":"Text","props":{"text":"{{info.x}}"}}""")
                },
                fn("mute", FunctionRisk.LOW, "屏蔽", params = listOf(FunctionParam("category", "类型", required = true))) { AssistantReply.Text("好") },
                fn("dim", FunctionRisk.LOW, "调亮度", params = listOf(FunctionParam("level", "亮度", problem = { v -> "亮度最高 10".takeIf { v.toInt() > 10 } }))) { AssistantReply.Text("好") },
                fn("color", FunctionRisk.LOW, "换颜色", params = listOf(FunctionParam("name", "颜色", required = true, options = listOf("红", "蓝"), ask = "红还是蓝？"))) { AssistantReply.Text("好") },
                fn("start", FunctionRisk.LOW, "启动", immediate = true) { AssistantReply.Text("启动了") },
                fn("volume", FunctionRisk.LOW, "调音量") { AssistantReply.Text("音量调好了") { undone++; AssistantReply.Text("音量恢复了") } },
                fn("go", FunctionRisk.LOW, "去设置") { AssistantReply.Open("settings", "打开") },
                fn("boom", FunctionRisk.LOW, "崩溃") { error("x") },
            )
        })
    }

    private fun fn(
        name: String, risk: FunctionRisk, example: String, requires: Set<RouteRequirement> = emptySet(),
        params: List<FunctionParam> = emptyList(), immediate: Boolean = false, output: QueryOutput? = null, run: suspend () -> AssistantReply,
    ) = AssistantFunction(name, name, name, risk, listOf(example), params, requires, immediate = immediate, output = output) { ran += it; run() }

    private val host = object : AssistantHost {
        override fun ensure(requires: Set<RouteRequirement>) = requires.isEmpty() || allowed
        override fun open(page: String, params: Map<String, String>): Boolean { opened += page; return true }
        override suspend fun approve(target: Any, reason: String): AppResult<Approval> { authCount++; return auth.map { Approval(target, Long.MAX_VALUE) } }
    }

    private fun session(cloud: CloudAgent? = null, habits: AssistantHabits? = null): AssistantSession {
        val model = object : IntentModel {
            override val intents = emptyList<String>()
            override fun understand(text: String) = intent
        }
        return AssistantSession(registry, LocalUnderstanding(registry, model), { cloud }, host, clock, habits)
    }

    private val AssistantSession.last get() = messages.value.last()

    /** 开场按钮把常用的放前面；只试过一两次、失败的、要补参数的不算；换账号不串 */
    @Test
    fun startersFollowHabits() = runTest {
        var user = "a"
        val habits = AssistantHabits(AccountStores(InMemoryKeyValueStoreFactory()::open) { user })
        fun starters() = assertIs<AssistantMessage.Reply>(session(habits = habits).messages.value.single()).suggestions
        val s = session(habits = habits)
        repeat(3) { s.send("开灯") }
        repeat(4) { s.send("调音量") }
        repeat(2) { s.send("去设置") }
        repeat(4) { s.send("崩溃") }
        repeat(3) { s.send("换颜色"); s.send("红") }
        assertEquals(listOf("调音量", "开灯"), starters())
        user = "b"
        assertEquals(emptyList(), starters())
        user = "a"
        repeat(50) { s.send("看信息") }
        assertEquals(listOf("看信息"), starters(), "很久不用的退出去")
    }

    @Test
    fun runsLowRiskDirectly() = runTest {
        val s = session()
        s.send("开灯")
        assertEquals("灯开了", assertIs<AssistantMessage.Reply>(s.last).text)
        assertFalse(s.busy.value)
    }

    @Test
    fun highRiskNeedsConfirmAndIdentity() = runTest {
        val s = session()
        s.send("开锁")
        val card = assertIs<AssistantMessage.Confirm>(s.last)
        assertTrue(ran.isEmpty(), "确认前不能执行")

        auth = AppResult.Failure(AppError.Platform("biometric_failed", "验证未通过"))
        s.confirm(card.id)
        assertEquals(ConfirmState.FAILED, assertIs<AssistantMessage.Confirm>(s.last).state)
        assertTrue(ran.isEmpty(), "身份验证没过不能执行")

        auth = AppResult.Success(Unit)
        s.send("开锁")
        val again = assertIs<AssistantMessage.Confirm>(s.last)
        s.confirm(again.id)
        s.confirm(again.id)
        assertEquals(1, ran.size, "重复点击只执行一次")
        assertEquals(ConfirmState.DONE, assertIs<AssistantMessage.Confirm>(s.last).state)
    }

    @Test
    fun confirmCanBeCancelledOrExpires() = runTest {
        val s = session()
        s.send("开锁")
        s.cancel(s.last.id)
        s.confirm(s.last.id)
        s.send("开锁")
        clock.advanceMillis(3 * 60_000L)
        s.confirm(s.last.id)
        assertEquals(ConfirmState.CANCELLED, assertIs<AssistantMessage.Confirm>(s.last).state)
        assertTrue(ran.isEmpty())
        assertEquals(0, authCount)
    }

    @Test
    fun unmetRequirementStopsAndOffersRetry() = runTest {
        allowed = false
        val s = session()
        s.send("开锁")
        assertEquals(listOf("开锁"), assertIs<AssistantMessage.Reply>(s.last).suggestions)
        assertTrue(ran.isEmpty())
    }

    @Test
    fun lowConfidenceAsksInsteadOfActing() = runTest {
        intent = Understanding("light_on", 0.6f)
        val s = session()
        s.send("亮堂点")
        assertTrue(ran.isEmpty())
        assertEquals(listOf("开灯"), assertIs<AssistantMessage.Reply>(s.last).suggestions)
    }

    @Test
    fun missingArgumentAsksAndUnknownArgumentIsDropped() = runTest {
        val s = session()
        intent = Understanding("mute", 0.95f)
        s.send("屏蔽掉")
        assertTrue(ran.isEmpty())
        intent = Understanding("mute", 0.95f, mapOf("category" to "活动", "evil" to "1"))
        s.send("屏蔽活动")
        assertEquals(mapOf("category" to "活动"), ran.single().args)
    }

    @Test
    fun answerToAQuestionFillsTheMissingArgument() = runTest {
        val s = session()
        suspend fun ask() {
            intent = Understanding("mute", 0.95f)
            s.send("屏蔽掉")
        }
        ask()
        // 单看这半句会认成别的功能，但它是在回答刚才的问题
        intent = Understanding("light_on", 0.7f)
        s.send("活动消息。")
        assertEquals(FunctionCall("mute", mapOf("category" to "活动消息")), ran.single())
        // 答过一次就结束，不影响后面的话
        intent = Understanding(null, 1f)
        s.send("点赞")
        assertEquals(1, ran.size)

        // 改主意了：明确的新指令照常执行，原来的问题作废
        ask()
        s.send("开灯")
        assertEquals("light_on", ran.last().name)
        intent = Understanding(null, 1f)
        s.send("点赞")
        assertEquals(2, ran.size)

        ask()
        intent = Understanding(null, 1f)
        s.send("算了")
        assertEquals("好的，有需要再叫我", assertIs<AssistantMessage.Reply>(s.last).text)
        // 不在可选范围里的答案会再问一次
        intent = Understanding("color", 0.95f, mapOf("name" to "绿"))
        s.send("换个绿色")
        assertEquals("红还是蓝？", assertIs<AssistantMessage.Reply>(s.last).text)
        intent = Understanding(null, 1f)
        s.send("紫")
        s.send("蓝")
        assertEquals(FunctionCall("color", mapOf("name" to "蓝")), ran.removeAt(ran.lastIndex))

        ask()
        s.clear()
        intent = Understanding(null, 1f)
        s.send("点赞")
        assertEquals(2, ran.size)
    }

    @Test
    fun yesRunsWhatWasSuggested() = runTest {
        val s = session()
        suspend fun unsure(call: Understanding, text: String) {
            intent = call
            s.send(text)
            intent = Understanding(null, 1f)
        }
        unsure(Understanding("mute", 0.6f, mapOf("category" to "评论")), "评论太多了")
        val asked = assertIs<AssistantMessage.Reply>(s.last)
        assertEquals("你是想「mute：评论」吗？", asked.text)
        // 快捷回复和用户说的是同一件事，不能换成示例里的参数
        s.send(asked.suggestions.single())
        assertEquals(FunctionCall("mute", mapOf("category" to "评论")), ran.single())
        s.send("是的")
        assertEquals(1, ran.size, "答过一次就结束")

        unsure(Understanding("light_on", 0.6f), "亮堂点")
        s.send("不是")
        assertEquals("好的，那换个说法告诉我", assertIs<AssistantMessage.Reply>(s.last).text)
        s.send("对")
        assertEquals(1, ran.size)

        // 高风险的一样要出确认卡片
        unsure(Understanding("unlock", 0.6f), "门")
        s.send("对。")
        assertIs<AssistantMessage.Confirm>(s.last)
        assertEquals(1, ran.size)
    }

    @Test
    fun continuesAfterLoginEvenWhenItWasAnAnswer() = runTest {
        val s = session()
        intent = Understanding("unlock", 0.6f)
        s.send("门")
        intent = Understanding(null, 1f)
        allowed = false
        s.send("是的")
        val retry = assertIs<AssistantMessage.Reply>(s.last).suggestions.single()
        allowed = true
        s.send(retry)
        assertEquals("unlock", assertIs<AssistantMessage.Confirm>(s.last).call.name)
    }

    @Test
    fun cardButtonEndsTheOpenQuestion() = runTest {
        val s = session()
        intent = Understanding("light_on", 0.6f)
        s.send("亮堂点")
        intent = Understanding(null, 1f)
        s.act(FunctionCall("go"), "去设置")
        s.send("好的")
        assertTrue(ran.none { it.name == "light_on" }, "「好的」是在回应刚才那一步")
    }

    @Test
    fun unreasonableArgumentIsTreatedAsMisheard() = runTest {
        intent = Understanding("dim", 0.95f, mapOf("level" to "80"))
        val offline = session()
        offline.send("充到80就停")
        assertEquals("亮度最高 10。你是想「dim」吗？", assertIs<AssistantMessage.Reply>(offline.last).text)
        // 有云端时让云端重新理解
        val online = session(cloud(call("light_on")))
        online.send("充到80就停")
        assertEquals(listOf("light_on"), ran.map { it.name })
        // 云端给出不合理的值，同样不执行
        val wrong = session(cloud(call("dim", """{"level":"80"}""")))
        wrong.send("充到80就停")
        assertTrue(assertIs<AssistantMessage.Reply>(wrong.last).failed)
        assertEquals(1, ran.size)
    }

    @Test
    fun opensPagesAndSurvivesCrash() = runTest {
        val s = session()
        s.send("去设置")
        assertEquals(listOf("settings"), opened)
        s.send("崩溃")
        assertTrue(assertIs<AssistantMessage.Reply>(s.last).failed)
        assertFalse(s.busy.value)
    }

    private fun cloud(vararg replies: String): CloudAgent {
        val queue = ArrayDeque(replies.toList())
        val engine = MockHttpEngine().route(HttpMethod.POST, "/chat/completions") { HttpResponse(200, mapOf("Content-Type" to "text/event-stream"), queue.removeFirst().encodeToByteArray()) }
        val http = HttpClient(engine, HttpConfig(baseUrlProvider = { "https://llm.test" }))
        return CloudAgent(LlmClient(LlmConfig("https://llm.test", "k", "m"), http), registry) { it.requires.isEmpty() || allowed }
    }

    private fun call(name: String, args: String = "{}") =
        sse("""{"tool_calls":[{"index":0,"id":"c1","type":"function","function":{"name":"$name","arguments":""}}]}""") +
            args.chunked(3).joinToString("") { sse("""{"tool_calls":[{"index":0,"function":{"arguments":${JsonPrimitive(it)}}}]}""") } + DONE

    private fun say(text: String) = text.chunked(2).joinToString("") { sse("""{"content":${JsonPrimitive(it)}}""") } + DONE

    private fun sse(delta: String) = "data: {\"choices\":[{\"delta\":$delta}]}\n\n"

    private fun answer(vararg blocks: String) = call("answer", """{"version":1,"blocks":[${blocks.joinToString(",")}]}""")
    private val AssistantMessage.Answer.text get() = blocks.filterIsInstance<MessageBlock.Text>().joinToString("|") { it.markdown }

    /** 回答边生成边显示，始终是同一条消息；块的 JSON 不能露出来 */
    @Test
    fun cloudAnswerGrowsInPlace() = runTest(UnconfinedTestDispatcher()) {
        val s = session(cloud(say("今天适合洗车"), answer("""{"id":"a","type":"markdown","text":"周末洗车"}""", """{"id":"b","type":"card","node":{"type":"Text","props":{"text":"卡片"}}}""")))
        val seen = mutableListOf<AssistantMessage>()
        val job = backgroundScope.launch { s.messages.collect { seen += it.last() } }
        s.send("今天适合洗车吗朋友")
        val replies = seen.filterIsInstance<AssistantMessage.Answer>()
        assertEquals("今天", replies.first().text)
        assertEquals("今天适合洗车", replies.last().text)
        assertTrue(replies.last().done)
        assertEquals(1, replies.map { it.id }.distinct().size)
        seen.clear()
        s.send("今天适合洗车吗朋友")
        val steps = seen.filterIsInstance<AssistantMessage.Answer>()
        assertTrue(steps.size > 5 && steps.none { "{" in it.text || "\"" in it.text }, steps.toString())
        assertTrue(steps.any { it.blocks.last() is MessageBlock.Pending }, "没写完的卡片只占位")
        assertIs<MessageBlock.Card>(steps.last().blocks[1])
        job.cancel()
    }

    /** 是不是卡片由工具调用决定，不看内容：正文本来就可能以 { 或反引号开头 */
    @Test
    fun answersThatLookLikeCodeStayText() = runTest {
        listOf("{\"type\":\"Column\"} 是一段 JSON", "`tire_pressure` 是胎压", "```\n{}\n```", "{ 开头").forEach { text ->
            val s = session(cloud(say(text)))
            s.send("今天适合洗车吗朋友")
            assertEquals(text, assertIs<AssistantMessage.Answer>(s.last).text)
        }
    }

    /** 说到一半断了：不留半句话，按没有云端处理 */
    @Test
    fun brokenCloudAnswerIsDropped() = runTest {
        val s = session(cloud(sse("""{"content":"今天适"}""")))
        s.send("今天适合洗车吗朋友")
        assertFalse(s.messages.value.any { it is AssistantMessage.Answer })
        assertIs<AssistantMessage.Reply>(s.last)
    }

    @Test
    fun cloudCannotSkipConfirmation() = runTest {
        val s = session(cloud(call("unlock")))
        s.send("芝麻开门")
        assertIs<AssistantMessage.Confirm>(s.last)
        assertTrue(ran.isEmpty(), "大模型不能直接执行高风险操作")
    }

    /** 大模型理解错了也不能把以后的事现在做 */
    @Test
    fun cloudCannotRunDelayedCommandsNow() = runTest {
        val s = session(cloud(call("start")))
        s.send("二十分钟后热一下车")
        assertTrue(ran.isEmpty())
        assertEquals(listOf("是的"), assertIs<AssistantMessage.Reply>(s.last).suggestions)
        s.send("是的")
        assertEquals("start", ran.single().name)
    }

    @Test
    fun cloudChangesCanBeUndone() = runTest {
        val s = session(cloud(call("volume")))
        s.send("有点吵")
        assertEquals(listOf("撤销"), assertIs<AssistantMessage.Reply>(s.last).suggestions)
        s.send("撤销")
        assertEquals(1, undone)
        assertEquals("音量恢复了", assertIs<AssistantMessage.Reply>(s.last).text)
    }

    @Test
    fun cloudIsToldWhatCannotBeScheduled() {
        val tools = registry.toToolRegistry().toOpenAiTools().toString()
        assertEquals(1, tools.split("不能定时").size - 1)
    }

    @Test
    fun cloudQueriesThenAnswersWithCard() = runTest {
        val s = session(cloud(call("info"), answer("""{"id":"a","type":"card","node":{"type":"Text","props":{"text":"值 {{info_1.x}}"}}}""")))
        s.send("随便问问")
        assertIs<MessageBlock.Card>(assertIs<AssistantMessage.Answer>(s.last).blocks.single())
        assertEquals("info", ran.single().name)
    }

    @Test
    fun cloudFailureFallsBackToLocalSuggestion() = runTest {
        intent = Understanding("light_on", 0.6f)
        val s = session(cloud("not json"))
        s.send("亮堂点")
        assertEquals(listOf("开灯"), assertIs<AssistantMessage.Reply>(s.last).suggestions)
    }

    /** 云端连续出问题：先停一会儿，直接用本地回答，不让用户每句都等 */
    @Test
    fun unhealthyCloudIsPaused() = runTest {
        intent = Understanding("light_on", 0.6f)
        var requests = 0
        val breaker = CircuitBreakers(clock, { true }) { _, _ -> }["cloud", LlmClient.BREAKER]
        val http = HttpClient(object : HttpEngine {
            override suspend fun execute(request: HttpRequest): HttpResponse { requests++; awaitCancellation() }
        }, HttpConfig(baseUrlProvider = { "https://llm.test" }))
        fun open() = session(CloudAgent(LlmClient(LlmConfig("https://llm.test", "k", "m"), http, breaker), registry) { true })
        repeat(3) { open().send("亮堂点") }
        assertEquals(45_000, testScheduler.currentTime, "每次最多等 15 秒")
        val s = open()
        s.send("亮堂点")
        assertEquals(3, requests)
        assertEquals(45_000, testScheduler.currentTime, "停用期间不用等")
        assertEquals(listOf("开灯"), assertIs<AssistantMessage.Reply>(s.last).suggestions)
        assertTrue(ran.isEmpty(), "退回本地也只是反问，不会自动执行")
    }

    /** 这句话太长被拒绝，不影响下一句 */
    @Test
    fun rejectedQuestionDoesNotPauseTheCloud() = runTest {
        val breaker = CircuitBreakers(clock, { true }) { _, _ -> }["cloud", LlmClient.BREAKER]
        val http = HttpClient(MockHttpEngine().route(HttpMethod.POST, "/chat/completions") { HttpResponse(400, emptyMap(), ByteArray(0)) }, HttpConfig(baseUrlProvider = { "https://llm.test" }))
        val s = session(CloudAgent(LlmClient(LlmConfig("https://llm.test", "k", "m"), http, breaker), registry) { true })
        repeat(4) { s.send("随便问问") }
        assertFalse(breaker.state.value.isOpen)
    }

    @Test
    fun groupsCoverEveryFunctionInOrder() {
        registry.register(object : AssistantSkill {
            override val id = "more"
            override val group = SkillGroup.SERVICE
            override val functions = listOf(fn("charge", FunctionRisk.QUERY, "充电") { AssistantReply.Text("") })
        })
        assertEquals(listOf(SkillGroup.VEHICLE, SkillGroup.SERVICE), registry.grouped.map { it.first })
        assertEquals(registry.functions, registry.grouped.flatMap { it.second })
    }

    @Test
    fun registryRejectsDuplicates() {
        assertFailsWith<IllegalArgumentException> {
            registry.register(object : AssistantSkill {
                override val id = "dup"
                override val group = SkillGroup.APP
                override val functions = listOf(fn("light_on", FunctionRisk.LOW, "x") { AssistantReply.Text("") })
            })
        }
    }

    private companion object { const val DONE = "data: [DONE]\n\n" }
}
