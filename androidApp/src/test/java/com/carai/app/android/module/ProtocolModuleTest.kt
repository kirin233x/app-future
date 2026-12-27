package com.carai.app.android.module

import android.app.Application
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.os.Looper
import com.carai.app.android.host.HostRuntime
import com.carai.app.android.preview.ShadowMMKV
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.time.Duration

/** 用协议文件里的样例调用真实的 Android Module，返回的字段和类型要与协议一致 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, shadows = [ShadowMMKV::class])
class ProtocolModuleTest {
    private val app = RuntimeEnvironment.getApplication()
    private val lm = app.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private val replies = mutableListOf<JSONObject>()

    @Before
    fun setUp() {
        HostRuntime::class.java.getDeclaredField("app").apply { isAccessible = true }.set(HostRuntime, app)
        shadowOf(lm).setProviderEnabled(LocationManager.GPS_PROVIDER, true)
    }

    private fun method(module: String, name: String): JSONObject {
        val all = JSONObject(File("../shared-core/protocol/$module.json").readText()).getJSONArray("methods")
        return all.objects().single { it.getString("name") == name }
    }

    private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }
    private fun JSONObject.sample() = JSONObject().also { o -> getJSONArray("params").objects().forEach { o.put(it.getString("name"), it.get("sample")) } }.toString()

    private fun locate() = KRLocationModule().call("current", method("KRLocationModule", "current").sample()) { replies += JSONObject(it as String) }

    @Test
    fun keyValue() {
        val kv = KRKVModule()
        listOf("put", "get", "contains", "keys", "remove").forEach { name ->
            val m = method("KRKVModule", name)
            val expected = if (name == "get") "4" else m.getJSONObject("returns").getString("sample")
            assertEquals(name, expected, kv.call(name, m.sample(), null))
        }
        assertEquals("0", kv.call("get", method("KRKVModule", "get").sample(), null))
    }

    @Test
    fun locationFieldsAndSingleReply() {
        locate()
        fun fix(lat: Double) = Location(LocationManager.GPS_PROVIDER).apply { latitude = lat; longitude = 121.0; accuracy = 5f; time = System.currentTimeMillis() }
        shadowOf(lm).simulateLocation(fix(31.0))
        shadowOf(lm).simulateLocation(fix(32.0))
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(20))
        assertEquals("只回调一次，之后的位置和超时都不再回调", 1, replies.size)
        val reply = replies.single()
        method("KRLocationModule", "current").getJSONArray("result").objects().forEach {
            assertTrue("${it.getString("name")}: ${it.getString("type")}", reply.get(it.getString("name")) is Number)
        }
        assertEquals(31.0, reply.getDouble("latitude"), 0.0)
    }

    @Test
    fun locationErrorsAreDeclared() {
        locate()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(20))
        shadowOf(lm).setProviderEnabled(LocationManager.GPS_PROVIDER, false)
        locate()
        val declared = method("KRLocationModule", "current").getJSONObject("errors").keys().asSequence().toSet()
        assertEquals(listOf("timeout", "disabled"), replies.map { it.getString("code") })
        assertTrue(declared.containsAll(replies.map { it.getString("code") }))
    }
}
