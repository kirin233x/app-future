package com.carai.app.core

import com.carai.app.core.json.jsonBody
import com.carai.app.core.json.parseJsonOrNull
import com.carai.app.core.log.ConsoleLogSink
import com.carai.app.core.log.Log
import com.carai.app.core.log.LogLevel
import com.carai.app.core.log.LogSink
import com.carai.app.core.log.MemoryLogSink
import com.carai.app.core.mask.MaskField
import com.carai.app.core.mask.MaskRule
import com.carai.app.core.mask.Masker
import com.carai.app.core.net.HttpClient
import com.carai.app.core.net.HttpConfig
import com.carai.app.core.net.HttpLogOptions
import com.carai.app.core.net.HttpDebugSettings
import com.carai.app.core.net.HttpMethod
import com.carai.app.core.net.LoggingInterceptor
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.net.RetryInterceptor
import com.carai.app.core.storage.InMemoryKeyValueStore
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.Serializable
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HttpLogTest {
    private val console = mutableListOf<String>()
    private val memory = MemoryLogSink()

    @Serializable
    data class Req(val phone: String, val pwd: String, val car: Car)

    @Serializable
    data class Car(val vin: String, val ak: String)

    private val body = jsonBody(Req("13812345678", "p@ss", Car("LSVAU2A37N2123456", "AK1")))

    @BeforeTest
    fun setUp() {
        Log.sinks = listOf(LogSink { _: LogLevel, _, m, _ -> console += m.split("\n") }, memory)
    }

    @AfterTest
    fun tearDown() {
        Log.sinks = listOf(ConsoleLogSink)
        Masker.fields = MaskField.DEFAULTS
    }

    private fun client(engine: MockHttpEngine, o: HttpLogOptions = HttpLogOptions()) =
        HttpClient(engine, HttpConfig("https://x.test"), listOf(RetryInterceptor(2, 1), LoggingInterceptor(o)))

    private fun ok() = MockHttpEngine().on(null, "/") { MockHttpEngine.json(200, """{"code":0,"data":{"refresh_token":"r-secret","list":[{"mobile":"13900001111"}]}}""") }

    private fun keyOf(line: String) = line.substringAfter('[').substringBefore(']')

    @Test
    fun everyLineCarriesTheKeyAndEverythingIsMasked() = runTest {
        client(ok()).requestText(HttpMethod.POST, "/login", mapOf("token" to "q-secret", "page" to 1), mapOf("Authorization" to "Bearer h-secret", "X-App" to "1"), body)
        val key = keyOf(console.first())
        assertTrue(console.all { keyOf(it) == key }, console.joinToString("\n"))
        assertTrue(console.first().startsWith("--> [$key] POST https://x.test/login"))
        assertEquals(1, console.count { it.startsWith("<-- [$key] 200") })
        val all = console.joinToString("\n")
        assertTrue("page=1" in all && "header X-App: 1" in all && "138****5678" in all && "139****1111" in all && "***********123456" in all)
        listOf("q-secret", "h-secret", "r-secret", "p@ss", "AK1", "13812345678").forEach { assertFalse(it in all, it) }
    }

    @Test
    fun maskOffOnlyAffectsTheConsole() = runTest {
        client(ok(), HttpLogOptions(mask = false)).requestText(HttpMethod.POST, "/login", headers = mapOf("Authorization" to "Bearer h-secret"), body = body)
        assertTrue("h-secret" in console.joinToString() && "p@ss" in console.joinToString() && "13812345678" in console.joinToString())
        listOf("h-secret", "p@ss", "13812345678", "r-secret").forEach { assertFalse(it in memory.dump(), it) }
    }

    @Test
    fun resendsGetTheirOwnKey() = runTest {
        var n = 0
        client(MockHttpEngine().on(null, "/") { if (n++ == 0) MockHttpEngine.text(503, "") else MockHttpEngine.text(200, "ok") }).requestText(HttpMethod.GET, "/a")
        val keys = console.filter { it.startsWith("-->") }.map(::keyOf)
        assertEquals(listOf(keys[0], keys[0] + "#2"), keys)
        assertEquals(keys, console.filter { it.startsWith("<--") }.map(::keyOf))
    }

    @Test
    fun longAndBinaryBodies() = runTest {
        client(MockHttpEngine().on(null, "/") { MockHttpEngine.text(200, "x".repeat(5_000)) }, HttpLogOptions(maxBodyChars = 3_000)).requestText(HttpMethod.GET, "/a")
        val key = keyOf(console.first())
        assertEquals(3_000, console.filter { "] body" in it && "截断" !in it }.sumOf { it.substringAfter(": ").length })
        assertTrue(console.all { keyOf(it) == key && it.length < 1_300 })
        assertTrue(console.any { "5000" in it })
        assertTrue(memory.entries().size in 3..8)
    }

    @Test
    fun releaseAlwaysMasksAndHidesDetails() {
        val s = HttpDebugSettings(InMemoryKeyValueStore(), debug = false)
        s.mask = false
        s.headers = true
        s.skipTlsVerify = true
        assertFalse(s.skipTlsVerify)
        assertEquals(HttpLogOptions(LogLevel.INFO, headers = false, body = false, mask = true), s.options())
    }

    @Test
    fun fieldRules() {
        fun mask(json: String) = Masker.maskJson(parseJsonOrNull(json)!!).toString()
        assertEquals("""{"id_card":"***","Access-Token":"***","task":"a","token":null}""", mask("""{"id_card":"1","Access-Token":{"a":1},"task":"a","token":null}"""))
        assertEquals("""{"phone":["138****5678","139****1111"],"n":{"lat":"22.5***"}}""", mask("""{"phone":[13812345678,"13900001111"],"n":{"lat":22.54321}}"""))
        assertEquals("""{"ext":"{\"sk\":\"***\"}"}""", mask("""{"ext":"{\"sk\":\"1\"}"}"""))
        Masker.fields = listOf(MaskField("orderNo", rule = MaskRule.keep(2, 2))) + Masker.fields
        assertEquals("""{"order_no":"AB**56"}""", mask("""{"order_no":"AB3456"}"""))
        assertEquals("https://x/a?token=***&q=你好", Masker.maskUrl("https://x/a?token=1&q=%E4%BD%A0%E5%A5%BD"))
    }
}
