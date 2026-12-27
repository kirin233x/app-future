package com.carai.app.core

import com.carai.app.core.config.Experiment
import com.carai.app.core.config.Experiments
import com.carai.app.core.config.RemoteConfig
import com.carai.app.core.json.AppJson
import com.carai.app.core.platform.DeviceInfo
import com.carai.app.core.platform.PlatformType
import com.carai.app.core.result.AppResult
import com.carai.app.core.storage.InMemoryKeyValueStore
import com.carai.app.core.time.AppClock
import com.carai.app.core.time.FixedClock
import com.carai.app.core.tracker.MemoryTrackerProvider
import com.carai.app.core.tracker.Tracker
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import kotlinx.serialization.json.JsonObject

class ExperimentsTest {
    private val layout = Experiment("layout", listOf("grid", "list"))
    private val kv = InMemoryKeyValueStore()
    private val clock = FixedClock(Instant.fromEpochMilliseconds(1_000))
    private val user = MutableStateFlow<String?>("u1")
    private val events = MemoryTrackerProvider()
    private var server = "{}"

    /** 每次新建就相当于重启 App */
    private fun launch(version: String = "1.5.0"): Pair<RemoteConfig, Experiments> {
        val config = RemoteConfig(kv, clock, overridable = true) { AppResult.Success(AppJson.parseToJsonElement(server) as JsonObject) }
        return config to Experiments(config, DeviceInfo(platform = PlatformType.ANDROID, appVersion = version, deviceId = "device-1"), clock, Tracker(clock, listOf(events)), user) { user.value }
    }

    private suspend fun started(version: String = "1.5.0") = launch(version).also { it.first.refresh() }.second
    private fun rule(extra: String = "", variants: String = """{"grid":50,"list":50}""") = """{"experiments":[{"id":"layout","variants":$variants$extra}]}"""

    @Test
    fun groupsAreStableAndEven() = runTest {
        server = rule()
        val app = started()
        val groups = (1..2000).associate { i -> user.value = "u$i"; "u$i" to app[layout] }
        assertTrue(groups.values.count { it == "list" } in 900..1100, "两组人数接近")
        val again = launch().second
        groups.forEach { (id, group) -> user.value = id; assertEquals(group, again[layout], "重启后不变") }
        // 和服务端约定的算法（docs/modules/config.md 里的 Python 版），结果不能变
        assertEquals(listOf("list", "grid", "grid", "list"), listOf("u1", "u2", "u3", "u9").map { groups[it] })
    }

    @Test
    fun switchingAccountMatchesAgain() = runTest {
        server = rule()
        val app = started()
        val seen = mutableListOf<String>()
        backgroundScope.launch { app.flow(layout).collect { seen += it.variant } }
        runCurrent()
        user.value = "u2"; runCurrent()
        user.value = "u1"; runCurrent()
        assertEquals(listOf("list", "grid", "list"), seen)
        user.value = null
        val guest = app[layout]
        assertEquals(guest, launch().second[layout], "没登录按设备分，重启不变")
    }

    @Test
    fun brokenOrUnmatchedRulesUseTheDefault() = runTest {
        val all = """{"list":100}"""
        server = rule(variants = all)
        assertEquals("list", started()[layout])
        val bad = mapOf(
            "不是数组" to """{"experiments":"oops"}""", "比例超过 100" to rule(variants = """{"grid":60,"list":60}"""), "负数" to rule(variants = """{"list":-1}"""),
            "区间写反" to rule(""","from":80,"to":20""", all), "不认识的方案" to rule(variants = """{"video":100}"""), "别的平台" to rule(""","platforms":["ios"]""", all),
            "版本太低" to rule(""","minVersion":"1.6.0"""", all), "版本太高" to rule(""","maxVersion":"1.4.9"""", all),
            "没开始" to rule(""","startMs":2000""", all), "已结束" to rule(""","endMs":1000""", all), "关闭" to """{"experiments":[]}""", "没下发" to "{}",
        )
        bad.forEach { (why, json) ->
            server = json
            val app = started()
            assertEquals("grid", app[layout], why)
            app.exposed(app.current(layout))
        }
        assertTrue(events.events.isEmpty(), "没进实验的不报曝光")
        // 一条写错不影响其他实验
        server = """{"experiments":[{"id":"other"},{"id":"layout","variants":$all}]}"""
        assertEquals("list", started()[layout])
    }

    @Test
    fun experimentsInOneLayerNeverOverlap() = runTest {
        val other = Experiment("other", listOf("old", "new"))
        server = """{"experiments":[{"id":"layout","layer":"feed","from":0,"to":50,"variants":{"list":100}},{"id":"other","layer":"feed","from":50,"to":100,"variants":{"new":100}}]}"""
        val app = started()
        (1..500).forEach { user.value = "u$it"; assertTrue((app[layout] == "list") != (app[other] == "new"), "每人正好在一个里") }
    }

    @Test
    fun exposureIsReportedOncePerGroup() = runTest {
        server = rule(variants = """{"list":100}""")
        val (config, app) = launch()
        config.refresh()
        app[layout]
        assertTrue(events.events.isEmpty(), "算出分组不等于看到")
        repeat(3) { app.exposed(app.current(layout)) }
        user.value = "u2"
        app.exposed(app.current(layout))
        assertEquals(listOf("list", "list"), events.events.map { it.params["variant"] })

        // 运行中关闭：立刻回到默认，不再上报
        server = "{}"
        config.refresh()
        assertEquals("grid", app[layout])
        user.value = "u3"
        app.exposed(app.current(layout))
        assertEquals(2, events.events.size)
        // 指定方案：全员生效，不算实验数据
        server = """{"exp.layout":"list"}"""
        config.refresh()
        assertEquals("list", app[layout])
        app.exposed(app.current(layout))
        assertEquals(2, events.events.size)
    }

    /** 时间跟着测试的虚拟时间走 */
    private fun TestScope.running(foreground: Flow<Boolean> = flowOf(true)): Pair<RemoteConfig, Experiments> {
        val live = object : AppClock { override fun now() = Instant.fromEpochMilliseconds(testScheduler.currentTime + skew) }
        val config = RemoteConfig(kv, live, overridable = true) { AppResult.Success(AppJson.parseToJsonElement(server) as JsonObject) }
        return config to Experiments(config, DeviceInfo(platform = PlatformType.ANDROID, appVersion = "1.5.0", deviceId = "device-1"), live, Tracker(live, listOf(events)), user, foreground) { user.value }
    }
    private var skew = 0L

    @Test
    fun startsAndEndsOnTime() = runTest {
        server = rule(""","startMs":5000,"endMs":9000""", """{"list":100}""")
        val (config, app) = running()
        config.refresh()
        val seen = mutableListOf<String>()
        backgroundScope.launch { app.flow(layout).collect { seen += "${it.variant}@${testScheduler.currentTime}" } }
        advanceTimeBy(60_000)
        assertEquals(listOf("grid@0", "list@5000", "grid@9000"), seen, "什么都没变，只是时间到了")
    }

    /** 手机休眠时等待不准、时间被校准过：回到前台马上重新算 */
    @Test
    fun checksAgainWhenComingBack() = runTest {
        server = rule(""","endMs":600000""", """{"list":100}""")
        val foreground = MutableStateFlow(true)
        val (config, app) = running(foreground)
        config.refresh()
        val seen = mutableListOf<String>()
        backgroundScope.launch { app.flow(layout).collect { seen += it.variant } }
        advanceTimeBy(1_000)
        foreground.value = false; runCurrent()
        skew = 700_000
        foreground.value = true; runCurrent()
        assertEquals(listOf("list", "grid"), seen)
    }

    /** 等着到点的时候不轮询：离得再远，一小时最多看一次；没有时间限制的一次都不看 */
    @Test
    fun waitingDoesNotPoll() = runTest {
        var reads = 0
        val live = object : AppClock { override fun now() = Instant.fromEpochMilliseconds(testScheduler.currentTime).also { reads++ } }
        suspend fun readsInOneDay(json: String): Int {
            server = json
            val config = RemoteConfig(InMemoryKeyValueStore(), live, overridable = true) { AppResult.Success(AppJson.parseToJsonElement(server) as JsonObject) }
            config.refresh()
            val app = Experiments(config, DeviceInfo(appVersion = "1.5.0", deviceId = "d"), live, Tracker(live, listOf(events)), user) { user.value }
            val job = backgroundScope.launch { app.flow(layout).collect { } }
            runCurrent(); reads = 0
            advanceTimeBy(24 * 3_600_000L)
            return reads.also { job.cancel() }
        }
        assertEquals(0, readsInOneDay(rule()))
        assertTrue(readsInOneDay(rule(""","endMs":9000000000000""")) <= 24 * 3)
    }

    /** 报的是用户看到的那个，不是上报那一刻算出来的 */
    @Test
    fun exposureBelongsToWhatWasShown() = runTest {
        server = rule(""","endMs":5000""", """{"list":100}""")
        val (config, app) = running()
        config.refresh()
        val shown = app.current(layout)
        advanceTimeBy(6_000)
        assertEquals("grid", app[layout], "已经结束")
        repeat(2) { app.exposed(shown) }
        assertEquals(listOf("list"), events.events.map { it.params["variant"] }, "看到的时候是 list，只报一次")
        app.exposed(app.current(layout))
        assertEquals(1, events.events.size, "结束以后显示的默认方案不算")

        server = rule("", """{"list":100}""")
        config.refresh()
        val old = app.current(layout)
        user.value = "u2"
        app.exposed(old)
        assertEquals(1, events.events.size, "旧账号看到的，不能记到新账号头上")
        // 配置重新下发、来回换账号都不重复报
        app.exposed(app.current(layout)); config.refresh(); user.value = "u1"; app.exposed(app.current(layout)); user.value = "u2"; app.exposed(app.current(layout))
        assertEquals(2, events.events.size)
    }
}
