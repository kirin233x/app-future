package com.carai.app.core

import com.carai.app.core.config.Experiment
import com.carai.app.core.config.Experiments
import com.carai.app.core.config.RemoteConfig
import com.carai.app.core.json.AppJson
import com.carai.app.core.platform.DeviceInfo
import com.carai.app.core.platform.PlatformType
import com.carai.app.core.result.AppResult
import com.carai.app.core.storage.InMemoryKeyValueStore
import com.carai.app.core.time.FixedClock
import com.carai.app.core.tracker.MemoryTrackerProvider
import com.carai.app.core.tracker.Tracker
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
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
        backgroundScope.launch { app.flow(layout).collect { seen += it } }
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
            app.exposed(layout)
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
        repeat(3) { app.exposed(layout) }
        user.value = "u2"
        app.exposed(layout)
        assertEquals(listOf("list", "list"), events.events.map { it.params["variant"] })

        // 运行中关闭：立刻回到默认，不再上报
        server = "{}"
        config.refresh()
        assertEquals("grid", app[layout])
        user.value = "u3"
        app.exposed(layout)
        assertEquals(2, events.events.size)
        // 指定方案：全员生效，不算实验数据
        server = """{"exp.layout":"list"}"""
        config.refresh()
        assertEquals("list", app[layout])
        app.exposed(layout)
        assertEquals(2, events.events.size)
    }
}
