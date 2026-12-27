package com.carai.app.domain.assistant

import com.carai.app.core.CoreGraph
import com.carai.app.core.permission.FakePermissionService
import com.carai.app.core.permission.Permission
import com.carai.app.core.permission.PermissionStatus
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.getOrNull
import com.carai.app.core.router.RouteRequirement
import com.carai.app.core.time.DateTimes
import com.carai.app.core.time.FixedClock
import com.carai.app.domain.AppConfig
import com.carai.app.domain.AppGraph
import com.carai.app.domain.api.MockApi
import com.carai.app.domain.assistant.understand.IntentWeights
import com.carai.app.domain.assistant.understand.LocalPlan
import com.carai.app.domain.assistant.understand.LocalSource
import com.carai.app.domain.assistant.understand.LocalUnderstanding
import com.carai.app.domain.assistant.understand.SpokenNumber
import com.carai.app.domain.assistant.understand.SpokenTime
import com.carai.app.domain.assistant.understand.TinyIntentModel
import com.carai.app.domain.message.MessageSender
import com.carai.app.domain.message.QuietDays
import com.carai.app.domain.message.QuietHours
import com.carai.app.domain.verify.Approval
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.toInstant

class IntentModelTest {
    private val model = TinyIntentModel(IntentWeights.bundled())
    private val registry = AppGraph(CoreGraph.forTest(), AppConfig()).assistant.apply { register(NavigationSkill(listOf(PageTarget("settings", "设置")))) }
    private val local = LocalUnderstanding(registry, model)

    /** 训练端和 App 端必须算出同样的结果，否则评测分数没有意义 */
    @Test
    fun matchesTrainingSide() {
        IntentModelGolden.rows.forEach { g ->
            val u = model.understand(g.text)
            assertEquals(g.intent, u.intent, g.text)
            assertTrue(abs(g.confidence - u.confidence) < 0.002f, "${g.text}：${g.confidence} / ${u.confidence}")
            assertEquals(g.slots, u.slots, g.text)
        }
    }

    @Test
    fun everyModelIntentHasAFunction() {
        // 扫码功能需要界面配合，由 ui 层登记
        val missing = model.intents.filter { registry[it] == null } - "scan_code"
        assertEquals(emptyList(), missing, "intent-model 里有语料、App 里没有对应功能")
    }

    @Test
    fun negationAndQuestionsDoNotTrigger() {
        listOf("不要解锁", "别开后备箱", "怎么解锁车辆", "为什么空调不制冷", "讲个笑话").forEach {
            assertTrue(local.understand(it) !is LocalPlan.Run, it)
        }
    }

    @Test
    fun splitsIndependentActions() {
        val plan = assertIs<LocalPlan.Run>(local.understand("打开空调然后锁车"))
        assertEquals(listOf("ac_on", "vehicle_lock"), plan.calls.map { it.name })
        // 前半句只是背景，不能拆
        assertEquals(listOf("vehicle_unlock"), assertIs<LocalPlan.Run>(local.understand("我到车旁边了，帮我开门")).calls.map { it.name })
    }

    @Test
    fun unreasonableValueIsNotRunDirectly() {
        assertEquals("空调只能调到 16 到 32 度", assertIs<LocalPlan.Unsure>(local.understand("空调调到80度")).problem)
        assertEquals("充电上限只能在 50% 到 100% 之间", assertIs<LocalPlan.Unsure>(local.understand("充到30就停")).problem)
        assertEquals("24", assertIs<LocalPlan.Run>(local.understand("空调调到24度")).calls.single().args["temperature"])
    }

    @Test
    fun fixedSentencesTakeArgumentsWithoutTheModel() {
        fun only(text: String) = assertIs<LocalPlan.Run>(local.understand(text), text).calls.single()
        mapOf("充到80就停" to "80", "帮我充到 90%" to "90%", "充电上限改成百分之八十。" to "百分之八十").forEach { (text, v) ->
            assertEquals(FunctionCall("charge_limit", mapOf("percent" to v)), only(text), text)
        }
        assertEquals("自驾 露营", only("搜一下自驾 露营！").args["keyword"])
        assertEquals("Model Y 脚垫", only("帮我搜索Model Y 脚垫").args["keyword"])
        // 参数不像钟点，不能当成预约充电
        listOf("我想到附近充电", "从公司到家充电够不够").forEach { assertNull(registry.matchPattern(it), it) }
        // 是在问进度，不是要改上限
        assertTrue((local.understand("充到90%了吗") as? LocalPlan.Run)?.calls?.none { it.name == "charge_limit" } ?: true)
        assertEquals(listOf("charge_limit", "vehicle_lock"), assertIs<LocalPlan.Run>(local.understand("充到80就停，然后锁车")).calls.map { it.name })
        assertNull(registry.matchPattern("搜"))
    }

    @Test
    fun searchOpensTheRightPage() = runTest {
        suspend fun open(text: String) = registry.matchPattern(text)!!.let { registry[it.name]!!.execute(it) }.let { assertIs<AssistantReply.Open>(it) }
        assertEquals("search" to mapOf("q" to "自驾游"), open("搜一下自驾游的帖子").let { it.page to it.params })
        assertEquals("charging_stations", open("搜一下附近的充电桩").page)
    }

    @Test
    fun muteLastsAsLongAsTheUserSaid() = runTest {
        val clock = FixedClock(DateTimes.fromMillis(1_000_000))
        val g = AppGraph(CoreGraph.forTest(clock = clock), AppConfig())
        val understand = LocalUnderstanding(g.assistant, model)
        mapOf("打开免打扰" to 480, "静音两小时" to 120, "免打扰半小时" to 30, "帮我静音一个半小时。" to 90, "静音 30 分钟" to 30, "1小时内别打扰我" to 60, "十分钟内不要打扰我" to 10).forEach { (text, minutes) ->
            val call = assertIs<LocalPlan.Run>(understand.understand(text), text).calls.single()
            assertIs<AssistantReply.Text>(g.assistant[call.name]!!.execute(call), text)
            assertEquals(clock.nowMillis() + minutes * 60_000L, g.message.notificationSettings.prefs.value.mutedUntil, text)
        }
        // 听不清或太久时不改设置
        val before = g.message.notificationSettings.prefs.value
        listOf("静音好几小时", "静音NaN小时", "静音100小时", "静音0分钟").forEach { assertTrue(assertIs<LocalPlan.Unsure>(understand.understand(it), it).problem != null, it) }
        assertEquals(before, g.message.notificationSettings.prefs.value)
    }

    @Test
    fun muteUntilAClock() = runTest {
        fun at(h: Int, m: Int = 0) = h * 60 + m
        mapOf(
            ("明早七点" to at(23)) to 8 * 60, ("明早七点" to at(1)) to 6 * 60, ("明早七点" to at(6)) to 25 * 60, ("早上七点" to at(22, 30)) to 510,
            ("七点" to at(14)) to 5 * 60, ("七点" to at(20)) to 11 * 60, ("今晚十点" to at(18)) to 4 * 60, ("明天下午三点" to at(10)) to 29 * 60, ("22:30" to at(22)) to 30,
        ).forEach { (said, minutes) -> assertEquals(minutes, SpokenTime.minutesUntil(said.first, said.second), said.toString()) }

        val clock = FixedClock(LocalDateTime(2026, 3, 4, 22, 30, 40).toInstant(DateTimes.timeZone()))
        val g = AppGraph(CoreGraph.forTest(clock = clock), AppConfig())
        val understand = LocalUnderstanding(g.assistant, model)
        listOf("免打扰到明早七点", "今晚静音到早上七点", "明早7点之前别打扰我").forEach { text ->
            g.message.notificationSettings.muteFor(0)
            val call = assertIs<LocalPlan.Run>(understand.understand(text), text).calls.single()
            assertTrue("到明天 07:00" in assertIs<AssistantReply.Text>(g.assistant[call.name]!!.execute(call), text).text)
            assertEquals(LocalDateTime(2026, 3, 5, 7, 0).toInstant(DateTimes.timeZone()).toEpochMilliseconds(), g.message.notificationSettings.prefs.value.mutedUntil, text)
        }
        // 设置页的「到早上 7:00」与助手一致
        g.message.notificationSettings.muteFor(0)
        assertEquals(null, g.message.notificationSettings.mutedUntilText())
        g.message.notificationSettings.muteUntilClock(7 * 60)
        assertEquals("明天 07:00", g.message.notificationSettings.mutedUntilText())
        g.message.notificationSettings.muteUntilClock(23 * 60)
        assertEquals("今天 23:00", g.message.notificationSettings.mutedUntilText())
    }

    @Test
    fun helpIsShortAndCoversEveryGroup() = runTest {
        val reply = assertIs<AssistantReply.Text>(registry["help"]!!.execute(FunctionCall("help")))
        val lines = reply.text.lines()
        registry.grouped.forEach { (group, functions) ->
            val line = lines.single { it.startsWith("${group.title}：") }
            assertTrue(functions.first().title in line && "介绍功能" !in line, line)
        }
        assertTrue(lines.all { it.length <= 40 }, "一行放不下就没人看了：$lines")
        assertEquals(registry.grouped.size.coerceAtMost(4), reply.suggestions.size)
    }

    @Test
    fun halfSentencesAreAskedBack() {
        mapOf("屏蔽消息" to "notify_mute", "帮我搜索一下" to "search", "打开页面" to "open_page").forEach { (text, name) ->
            assertEquals(FunctionCall(name), assertIs<LocalPlan.Run>(local.understand(text), text).calls.single())
        }
    }

    /** 没听懂的话由用户决定要不要反馈：点了才打开反馈页，内容带上原话 */
    @Test
    fun misunderstoodWordsCanBeReported() = runTest {
        val opened = mutableListOf<Pair<String, String?>>()
        val host = object : AssistantHost {
            override fun ensure(requires: Set<RouteRequirement>) = true
            override fun open(page: String, params: Map<String, String>) = opened.add(page to params["content"])
            override suspend fun approve(target: Any, reason: String) = AppResult.Success(Approval(target, Long.MAX_VALUE))
        }
        val s = AssistantSession(registry, local, { null }, host, FixedClock(DateTimes.fromMillis(1_000_000)))
        fun reply() = assertIs<AssistantMessage.Reply>(s.messages.value.last())
        s.send("今天天气怎么样")
        assertTrue("反馈这句话" in reply().suggestions)
        assertTrue(opened.isEmpty())
        s.send("反馈这句话")
        assertEquals("feedback", opened.single().first)
        assertTrue("「今天天气怎么样」" in opened.single().second!!)

        s.send("开始充电")
        assertTrue(reply().text.startsWith("你是想"), reply().text)
        s.send("不是")
        assertTrue("反馈这句话" in reply().suggestions)
        s.send("反馈这句话")
        assertTrue("「开始充电」" in opened.last().second!!)

        s.send("今天天气怎么样")
        s.send("你能做什么")
        s.send("反馈这句话")
        assertTrue(opened.size == 2 || opened.last().second?.contains("天气") != true, "隔了一句就不再指那句话")
    }

    @Test
    fun changingTheSubjectIsNotAnAnswer() = runTest {
        val opened = mutableListOf<String>()
        val host = object : AssistantHost {
            override fun ensure(requires: Set<RouteRequirement>) = true
            override fun open(page: String, params: Map<String, String>) = opened.add(page)
            override suspend fun approve(target: Any, reason: String) = AppResult.Success(Approval(target, Long.MAX_VALUE))
        }
        val s = AssistantSession(registry, local, { null }, host, FixedClock(DateTimes.fromMillis(1_000_000)))
        fun said() = assertIs<AssistantMessage.Reply>(s.messages.value.last()).text
        listOf("屏蔽消息", "打开页面").forEach {
            s.send(it)
            s.send("今天天气怎么样")
            assertTrue(said().startsWith("这个我还不会"), "$it：${said()}")
        }
        s.send("屏蔽消息")
        s.send("活动消息")
        assertTrue(said().startsWith("不再接收"), said())
        s.send("打开页面")
        s.send("设置")
        s.send("搜索")
        s.send("今天天气怎么样")
        assertEquals(listOf("settings", "search"), opened)
    }

    @Test
    fun sentencePatternsRejectMistakes() {
        assertFailsWith<IllegalArgumentException> { SentencePattern("查订单") }
        assertFailsWith<IllegalArgumentException> { SentencePattern("搜(.*){keyword}") }
        assertFailsWith<IllegalArgumentException> {
            AssistantFunction("a", "a", "a", FunctionRisk.LOW, listOf("a"), patterns = listOf("找{word}")) { AssistantReply.Text("") }
        }
        assertEquals(mapOf("from" to "深圳", "to" to "广州"), SentencePattern("从{from}到{to}").match("从深圳到广州"))
    }

    @Test
    fun handlesAnyInput() {
        listOf("", " ", "。", "😀😀", "a".repeat(5000), "\u0000\n\t", "反馈：" + "空调不制冷，".repeat(40)).forEach { model.understand(it) }
        assertNull(model.understand("").intent)
    }

    @Test
    fun parsesSpokenClock() {
        mapOf(
            "晚上十点" to 22 * 60, "晚上十点半" to 22 * 60 + 30, "早上7点" to 7 * 60, "22:30" to 22 * 60 + 30, "22:05" to 22 * 60 + 5, "下午三点一刻" to 15 * 60 + 15,
            "晚上十二点" to 0, "晚上一点" to 60, "凌晨 2 点" to 120, "中午十二点" to 720, "中午一点" to 780, "24点" to 0, "第二天早上七点" to 420, "二十三点四十五分" to 23 * 60 + 45, "明早7点" to 420, "明天早上七点" to 420, "晚10点" to 22 * 60, "每晚十点" to 22 * 60, "从深夜两点" to 120, "七点整" to 420, "十点零五分" to 605,
        ).forEach { (text, v) -> assertEquals(v, SpokenTime.parse(text), text) }
        listOf("", "今晚十点", "十点钟左右", "25点", "10:75", "明天", "十").forEach { assertNull(SpokenTime.parse(it), it) }
        assertEquals(22 * 60 to 7 * 60, SpokenTime.range("十点", "七点"))
        assertEquals(12 * 60 to 14 * 60, SpokenTime.range("12点", "14点"))
        // 结束时间没说上午下午：取开始之后最先到的那个
        mapOf(
            ("下午两点" to "四点") to (14 to 16), ("晚上八点" to "十点") to (20 to 22), ("晚上十点" to "十二点") to (22 to 0), ("晚上十点" to "七点") to (22 to 7),
            ("中午十二点" to "两点") to (12 to 14), ("早上九点" to "七点") to (9 to 19), ("凌晨一点" to "五点") to (1 to 5), ("晚上十一点" to "13点") to (23 to 13), ("两点" to "下午四点") to (14 to 16),
        ).forEach { (said, hours) -> assertEquals(hours.first * 60 to hours.second * 60, SpokenTime.range(said.first, said.second), said.toString()) }
    }

    @Test
    fun quietHoursBySpeaking() = runTest {
        val g = AppGraph(CoreGraph.forTest(), AppConfig())
        val host = object : AssistantHost {
            override fun ensure(requires: Set<RouteRequirement>) = true
            override fun open(page: String, params: Map<String, String>) = true
            override suspend fun approve(target: Any, reason: String) = AppResult.Success(Approval(target, Long.MAX_VALUE))
        }
        val s = AssistantSession(g.assistant, LocalUnderstanding(g.assistant, model), { null }, host, g.core.clock)
        fun quiet() = g.message.notificationSettings.prefs.value.quietHours
        s.send("每天晚上十点到早上七点免打扰")
        assertEquals(QuietHours(true, 22 * 60, 7 * 60), quiet(), s.messages.value.last().toString())
        s.send("关闭免打扰")
        assertEquals(false, quiet().enabled)
        s.send("23:30到6:30别打扰我")
        assertEquals(QuietHours(true, 23 * 60 + 30, 6 * 60 + 30), quiet())
        // 只说一半时依次问开始和结束
        s.send("设置免打扰时段")
        s.send("晚上十一点")
        s.send("早上八点")
        assertEquals(QuietHours(true, 23 * 60, 8 * 60), quiet(), s.messages.value.last().toString())
        listOf("从晚上十点到早上七点免打扰", "每晚十点至明早七点不要打扰我", "把免打扰时间改成晚上十点到七点").forEach {
            s.send("关闭免打扰")
            s.send(it)
            assertEquals(QuietHours(true, 22 * 60, 7 * 60), quiet(), it)
        }
        listOf("工作日晚上十点到早上七点免打扰", "周一到周五晚上十点到七点别打扰我").forEach {
            s.send("关闭免打扰")
            s.send(it)
            assertEquals(QuietHours(true, 22 * 60, 7 * 60, QuietDays.WORKDAYS), quiet(), it)
        }
        s.send("把免打扰时间改成晚上十一点到七点")
        assertEquals(QuietHours(true, 23 * 60, 7 * 60, QuietDays.WORKDAYS), quiet(), "没说哪几天就保持原来的")
        s.send("周末下午一点到三点免打扰")
        assertEquals(QuietHours(true, 13 * 60, 15 * 60, QuietDays.WEEKEND), quiet())
        s.send("每天23点到8点免打扰")
        s.send("每天十点到十点免打扰")
        assertEquals(QuietHours(true, 23 * 60, 8 * 60), quiet())
    }

    /** 说的是以后，不能现在就动车 */
    @Test
    fun delayedVehicleCommandsAreNotRunNow() = runTest {
        val g = AppGraph(CoreGraph.forTest(), AppConfig(useMockApi = true))
        g.login("13812345678", MockApi.MOCK_SMS_CODE)
        val host = object : AssistantHost {
            override fun ensure(requires: Set<RouteRequirement>) = true
            override fun open(page: String, params: Map<String, String>) = true
            override suspend fun approve(target: Any, reason: String) = AppResult.Success(Approval(target, Long.MAX_VALUE))
        }
        g.vehicles.refresh()
        fun acOn() = g.vehicles.status.value!!.acOn
        val s = AssistantSession(g.assistant, LocalUnderstanding(g.assistant, model), { null }, host, g.core.clock)
        s.send("关闭空调")
        listOf("十分钟后打开空调", "每天早上七点打开空调", "明天早上把空调打开", "半小时后打开空调", "过十分钟打开空调", "七点半打开空调", "待会打开空调").forEach {
            s.send(it)
            assertEquals(false, acOn(), it)
            assertTrue("不能定时" in s.messages.value.last().toString(), "$it → ${s.messages.value.last()}")
        }
        s.send("是的")
        assertEquals(true, acOn(), "用户同意后马上执行")
        s.send("半小时后解锁车辆")
        assertTrue(s.messages.value.none { it is AssistantMessage.Confirm })
        // 时间说的是出发，空调要现在开
        listOf("我十分钟后出发，先开空调", "一会要用车，开一下空调", "打开空调，调到二十二点五度").forEach {
            s.send("关闭空调")
            s.send(it)
            assertEquals(true, acOn(), "$it → ${s.messages.value.last()}")
        }
        // 只说了明天，不能改成每天
        s.send("明天八点到十点免打扰")
        assertEquals(false, g.message.notificationSettings.prefs.value.quietHours.enabled)
    }

    @Test
    fun negatedCommandsAreNotRun() {
        mapOf("不要打开免打扰" to "dnd_on", "不要关闭免打扰" to "dnd_off", "先别打开空调" to "ac_on", "千万别解锁车辆" to "vehicle_unlock", "不用锁车了" to "vehicle_lock")
            .forEach { (text, name) -> assertEquals(LocalPlan.Declined(name), local.understand(text), text) }
        // 带否定词，但本身就是一个功能的说法
        assertEquals("dnd_on", assertIs<LocalPlan.Run>(local.understand("别打扰我")).calls.single().name)
        assertEquals("notify_unmute", assertIs<LocalPlan.Run>(local.understand("别屏蔽活动消息")).calls.single().name)
        listOf("空调怎么打开", "不想开空调", "解锁要密码吗", "忘记锁车怎么办").forEach { assertTrue(local.understand(it) !is LocalPlan.Run, it) }
    }

    /** 页面里能办的事：带用户过去，不替用户操作 */
    /** 页面登记的每个名字，说「打开 xx」都要真的打开它；这些名字单靠模型会听错或听不懂 */
    @Test
    fun everyPageNameCanBeOpened() = runTest {
        val names = listOf("爱车", "首页", "论坛", "我的订单", "待付款订单", "消息", "预约试驾", "驾驶评分", "我的反馈", "充电站")
        val assistant = AppGraph(CoreGraph.forTest(), AppConfig()).assistant.apply { register(NavigationSkill(names.mapIndexed { i, n -> PageTarget("p$i", n) })) }
        val understanding = LocalUnderstanding(assistant, model)
        names.forEachIndexed { i, n ->
            listOf("打开$n", "帮我打开$n", "进入$n。", "去$n", "怎么进$n？", "${n}在哪里看", "${n}怎么打开").forEach { said ->
                val call = assertIs<LocalPlan.Run>(understanding.understand(said), said).calls.single()
                assertEquals("p$i", assertIs<AssistantReply.Open>(assistant[call.name]!!.execute(call), said).page, said)
            }
        }
        listOf("爱车在哪", "我的车在哪里？").forEach { assertEquals("find_car", assertIs<LocalPlan.Run>(understanding.understand(it), it).calls.single().name, "要找车，不是找页面") }
        assertEquals("charging_search", assertIs<LocalPlan.Run>(understanding.understand("充电站在哪")).calls.single().name, "直接列出来，比打开页面快")
    }

    /** 卡片按钮带来的条件只交给声明了能筛选的页面 */
    @Test
    fun filterGoesOnlyToPagesThatReadIt() = runTest {
        val f = NavigationSkill(listOf(PageTarget("stations", "充电站", filterable = true), PageTarget("settings", "设置"))).functions.single()
        suspend fun open(page: String) = assertIs<AssistantReply.Open>(f.execute(FunctionCall("open_page", mapOf("page" to page, "filter" to "fast")))).params
        assertEquals(mapOf("filter" to "fast"), open("充电站"))
        assertEquals(emptyMap(), open("设置"))
    }

    @Test
    fun tasksOpenTheirPage() = runTest {
        val skill = NavigationSkill(listOf(PageTarget("bookings", "我的预约", tasks = listOf("取消我的预约")), PageTarget("settings", "设置", params = mapOf("a" to "1"), tasks = listOf("退出登录"))))
        val r = AssistantRegistry().apply { register(skill) }
        val understand = LocalUnderstanding(r, model)
        mapOf("帮我取消我的预约。" to "bookings", "退出登录" to "settings").forEach { (text, page) ->
            val call = assertIs<LocalPlan.Run>(understand.understand(text), text).calls.single()
            val reply = assertIs<AssistantReply.Open>(r[call.name]!!.execute(call), text)
            assertEquals(page, reply.page)
            assertTrue("自己操作" in reply.text, "不能让人以为已经办好了：${reply.text}")
        }
        assertTrue(understand.understand("不要退出登录") !is LocalPlan.Run)
    }

    @Test
    fun lastChangeCanBeUndone() = runTest {
        val g = AppGraph(CoreGraph.forTest(), AppConfig(useMockApi = true))
        g.login("13812345678", MockApi.MOCK_SMS_CODE)
        g.vehicles.refresh()
        val host = object : AssistantHost {
            override fun ensure(requires: Set<RouteRequirement>) = true
            override fun open(page: String, params: Map<String, String>) = true
            override suspend fun approve(target: Any, reason: String) = AppResult.Success(Approval(target, Long.MAX_VALUE))
        }
        val s = AssistantSession(g.assistant, LocalUnderstanding(g.assistant, model), { null }, host, g.core.clock)
        fun last() = s.messages.value.last() as AssistantMessage.Reply
        val prefs = g.message.notificationSettings.prefs.value
        s.send("撤销")
        assertTrue("没有可以撤销" in last().text)

        s.send("每天晚上十点到早上七点免打扰")
        assertTrue("撤销" in last().suggestions)
        // 中间查了别的，不影响撤销
        s.send("看看车况")
        s.send("撤销")
        assertEquals(prefs, g.message.notificationSettings.prefs.value)
        s.send("撤销")
        assertTrue("没有可以撤销" in last().text, "只能撤销一次")

        val charge = g.vehicles.chargeSettings().getOrNull()
        s.send("每天晚上十点到早上六点充电，打开免打扰")
        assertTrue(g.message.notificationSettings.prefs.value.mutedUntil > 0)
        s.send("改回来")
        assertEquals(charge, g.vehicles.chargeSettings().getOrNull(), "一句话里改的几处一起恢复")
        assertEquals(prefs, g.message.notificationSettings.prefs.value)

        // 后来在设置页改过，不能盖掉
        s.send("屏蔽活动消息")
        g.message.notificationSettings.update { it.copy(showPreview = false) }
        val edited = g.message.notificationSettings.prefs.value
        s.send("撤销")
        assertEquals(edited, g.message.notificationSettings.prefs.value)
        assertTrue(last().failed)

        // 打开空调不是设置，不能撤销到更早的那次
        s.send("屏蔽点赞消息")
        s.send("打开空调")
        s.send("撤销")
        assertTrue("没有可以撤销" in last().text)
    }

    @Test
    fun explainsWhyNotificationsAreSilent() = runTest {
        val permissions = FakePermissionService(grantOnRequest = false)
        val g = AppGraph(CoreGraph.forTest(permissionService = permissions, clock = FixedClock(LocalDateTime(2026, 3, 4, 22, 0).toInstant(DateTimes.timeZone()))), AppConfig())
        val understand = LocalUnderstanding(g.assistant, model)
        suspend fun say(text: String): AssistantReply {
            val call = assertIs<LocalPlan.Run>(understand.understand(text), text).calls.single()
            return g.assistant[call.name]!!.execute(call)
        }
        assertTrue("系统通知没有开" in say("为什么收不到通知？").text)
        permissions.statuses[Permission.NOTIFICATIONS] = PermissionStatus.GRANTED
        assertEquals(false, "系统通知" in say("收不到通知").text)

        say("关闭所有通知")
        assertEquals(false, g.message.notificationSettings.prefs.value.enabled)
        say("免打扰到明早七点")
        say("屏蔽点赞和评论")
        g.message.notificationSettings.block(MessageSender("u1", "路人"))
        val text = say("通知怎么没声音").text
        listOf("推送关着", "临时静音到明天 07:00", "不接收：赞和收藏、评论和 @", "屏蔽了 1 个人").forEach { assertTrue(it in text, "$it 不在：$text") }
        say("打开推送")
        assertEquals(true, g.message.notificationSettings.prefs.value.enabled)

        val before = g.message.notificationSettings.prefs.value
        assertTrue("不能关闭" in say("关闭安全告警").text)
        assertTrue(understand.understand("屏蔽除了安全告警以外的消息") !is LocalPlan.Run)
        assertEquals(before, g.message.notificationSettings.prefs.value)
    }

    @Test
    fun acIsAdjustedRelatively() = runTest {
        val g = AppGraph(CoreGraph.forTest(), AppConfig(useMockApi = true))
        g.login("13812345678", MockApi.MOCK_SMS_CODE)
        g.vehicles.refresh()
        val understand = LocalUnderstanding(g.assistant, model)
        suspend fun say(text: String): AssistantReply {
            val call = assertIs<LocalPlan.Run>(understand.understand(text), text).calls.single()
            return g.assistant[call.name]!!.execute(call)
        }
        fun target() = g.vehicles.status.value!!.acTargetCelsius
        say("关闭空调")
        assertTrue("没有开" in say("再低两度").text)
        assertEquals(false, g.vehicles.status.value!!.acOn)

        say("空调调到24度")
        assertTrue("调高还是调低" in say("调节空调温度").text)
        say("空调调低两度"); assertEquals(22.0, target())
        say("把温度调高 3 度"); assertEquals(25.0, target())
        say("空调再调低一点。"); assertEquals(24.0, target())
        assertTrue("调高还是调低" in say("太热了").text); assertEquals(24.0, target(), "没说是车里，只问不动")
        say("车里太热了"); assertEquals(22.0, target())
        say("车里有点冷"); assertEquals(24.0, target())
        say("空调调到最高"); assertEquals(32.0, target())
        say("把温度调到最低"); assertEquals(16.0, target())
        say("空调调到 24 度")
        assertTrue(understand.understand("今天太热了") !is LocalPlan.Run)
        say("调低十度"); assertEquals(16.0, target(), "不低于最低温度")
        assertTrue("最低" in say("再低一点").text)
        for (text in listOf("空调再低两度", "空调低两度", "把空调温度调低两度", "温度再低 2 度", "把温度再调低两度")) {
            assertEquals("ac_adjust", assertIs<LocalPlan.Run>(understand.understand(text), text).calls.single().name, text)
        }
        assertTrue(understand.understand("调低二十度") !is LocalPlan.Run)
        assertTrue(understand.understand("今天比昨天低两度") !is LocalPlan.Run)
    }

    /** 新增功能时最容易犯的错：说法被别的功能抢走，或整句命中示例、把句子里的参数丢了 */
    @Test
    fun registeredPhrasesReachTheirOwnFunction() {
        val problems = registry.functions.flatMap { f ->
            (f.examples + f.openers + f.sayings.keys).mapNotNull { text ->
                val plan = local.understand(text)
                val call = (plan as? LocalPlan.Run)?.calls?.singleOrNull()
                val said = registry.matchPattern(text)
                when {
                    call?.name != f.name -> "「$text」应该是 ${f.name}，实际是 $plan"
                    text !in f.openers && said != null && said.args != call.args -> "「$text」的参数 ${said.args} 丢了，不要写进 examples"
                    else -> null
                }
            }
        }
        assertTrue(problems.isEmpty(), problems.joinToString("\n"))
    }

    /** 没有停顿词的连说。以前「锁车开空调26度」只开空调，锁车被悄悄丢掉 */
    @Test
    fun actionsSaidInOneBreathAreAllDone() {
        fun calls(text: String) = (local.understand(text) as? LocalPlan.Run)?.calls.orEmpty().map { it.name to it.args }
        val none = emptyMap<String, String>()
        assertEquals(listOf("vehicle_lock" to none, "ac_off" to none), calls("帮我锁车关空调吧"))
        assertEquals(listOf("ac_off" to none, "vehicle_lock" to none), calls("关空调再锁车"))
        assertEquals(listOf("vehicle_lock" to none, "window_close" to none, "ac_off" to none), calls("锁车关窗关空调"))
        assertEquals(listOf("vehicle_lock" to none, "ac_on" to mapOf("temperature" to "26")), calls("锁车开空调26度"))
        listOf("锁车关空调没", "能锁车关空调吗", "锁车别关空调", "不锁车关空调", "昨天锁车关空调", "空调关了锁车没", "锁车开空调60度").forEach {
            assertTrue(calls(it).isEmpty(), "$it：${calls(it)}")
        }
    }

    /** 说了两件事只听出一件时要问，不能只做一件；「解锁车」里没有「锁车」 */
    @Test
    fun asksWhenAnotherActionWasMissed() {
        listOf("锁车开空调26度可以吗", "锁车帮我把空调打开").forEach {
            val plan = assertIs<LocalPlan.Unsure>(local.understand(it), it)
            assertEquals("ac_on" to "一次说了几件事，我没听全", plan.call.name to plan.problem)
        }
        listOf("帮我解锁车" to "vehicle_unlock", "开窗通风" to "window_open", "锁车状态怎么样" to "vehicle_status").forEach { (text, name) ->
            assertEquals(name, assertIs<LocalPlan.Run>(local.understand(text), text).calls.single().name)
        }
    }

    /** 联调时要能看出是哪一步认出来的 */
    @Test
    fun explainsWhichStepUnderstood() {
        fun source(text: String) = local.explain(text).source
        assertEquals(LocalSource.EXAMPLE, source("打开空调"))
        assertEquals(LocalSource.DECLINED, source("不要打开空调"))
        assertEquals(LocalSource.SPLIT, source("打开空调然后锁车"))
        assertEquals(LocalSource.PATTERN, source("空调再低两度"))
        val chat = local.explain("今天天气不错啊")
        assertEquals(LocalSource.MODEL, chat.source)
        assertEquals(model.understand("今天天气不错啊"), chat.guess)
    }

    @Test
    fun parsesSpokenNumbers() {
        mapOf("23" to 23.0, "22.5" to 22.5, "二十四" to 24.0, "十八" to 18.0, "二十" to 20.0, "十" to 10.0, "二十四度半" to 24.5, "二十二点五" to 22.5, "两" to 2.0)
            .forEach { (text, v) -> assertEquals(v, SpokenNumber.parse(text), text) }
        listOf("", "很冷", "二三", "点五", "NaN", "Infinity").forEach { assertNull(SpokenNumber.parse(it), it) }
    }
}
