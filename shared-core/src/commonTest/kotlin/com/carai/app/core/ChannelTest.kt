package com.carai.app.core

import com.carai.app.core.bridge.ChannelNavigator
import com.carai.app.core.bridge.FakeNativeChannel
import com.carai.app.core.bridge.NativeFileSystem
import com.carai.app.core.bridge.NativeHttpEngine
import com.carai.app.core.bridge.NativeKeyValueStore
import com.carai.app.core.bridge.NativeModuleNames
import com.carai.app.core.bridge.NativePermissionService
import com.carai.app.core.bridge.NativeTrackerProvider
import com.carai.app.core.bridge.parseNativeObject
import com.carai.app.core.json.asString
import com.carai.app.core.net.HttpMethod
import com.carai.app.core.net.HttpRequest
import com.carai.app.core.net.MultipartPart
import com.carai.app.core.net.TransferProgress
import com.carai.app.core.permission.Permission
import com.carai.app.core.permission.PermissionStatus
import com.carai.app.core.tracker.TrackEvent
import com.carai.app.core.tracker.TrackType
import com.carai.app.core.util.Codec
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import com.carai.app.core.router.NavCommand
import com.carai.app.core.router.RouteEntry
import com.carai.app.core.router.RouteTransition
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 原生通道协议：平台能力 → JSON 参数 → 原生返回 → 解析（docs/modules/bridge.md） */
class ChannelTest {
    @Test
    fun kvProtocol() {
        val store = HashMap<String, String>()
        val ch = FakeNativeChannel()
            .onSync("KRKVModule.put") { p -> val o = parseNativeObject(p); store[o["key"].asString()!!] = o["value"].asString()!!; "" }
            .onSync("KRKVModule.get") { p -> val o = parseNativeObject(p); store[o["key"].asString()!!] ?: o["default"].asString()!! }
            .onSync("KRKVModule.contains") { p -> if (store.containsKey(parseNativeObject(p)["key"].asString())) "1" else "0" }
            .onSync("KRKVModule.keys") { JsonArray(store.keys.map { kotlinx.serialization.json.JsonPrimitive(it) }).toString() }
        val kv = NativeKeyValueStore("settings", ch)
        assertNull(kv.getString("name"))
        kv.putString("name", "car")
        kv.putBoolean("flag", true)
        kv.putInt("count", 3)
        assertEquals("car", kv.getString("name"))
        assertTrue(kv.getBoolean("flag"))
        assertEquals(3, kv.getInt("count"))
        assertEquals(7, kv.getInt("missing", 7))
        assertEquals(setOf("name", "flag", "count"), kv.keys())
        assertEquals("settings", parseNativeObject(ch.calls.first().params)["id"].asString())
    }

    @Test
    fun httpStreamProgressAndComplete() = runTest {
        val ch = FakeNativeChannel().onAsync("KRHttpModule.request") { p, emit ->
            val o = parseNativeObject(p)
            assertEquals("POST", o["method"].asString())
            assertEquals("t", (o["headers"] as JsonObject)["X-A"].asString())
            assertEquals("file", ((o["multipart"] as JsonArray)[1] as JsonObject)["name"].asString())
            emit("""{"event":"progress","bytes":5,"total":10}""")
            emit("""{"event":"complete","status":201,"headers":{"Content-Type":"text/plain"},"bodyBase64":"${Codec.base64Encode("ok".encodeToByteArray())}"}""")
        }
        val progress = mutableListOf<TransferProgress>()
        val resp = NativeHttpEngine(ch).execute(
            HttpRequest(
                HttpMethod.POST, "https://x/upload", headers = mapOf("X-A" to "t"),
                multipart = listOf(MultipartPart.field("a", "1"), MultipartPart.file("file", "/tmp/a.png")),
                onProgress = { progress += it },
            ),
        )
        assertEquals(201, resp.status)
        assertEquals("ok", resp.body.decodeToString())
        assertEquals(listOf(TransferProgress(5, 10)), progress)
    }

    @Test
    fun permissionAndTracker() = runTest {
        val ch = FakeNativeChannel().onAsync("KRPermissionModule.request") { _, emit -> emit("""{"ok":true,"status":"granted"}""") }
        assertEquals(PermissionStatus.GRANTED, NativePermissionService(ch).request(Permission.CAMERA))
        NativeTrackerProvider(ch).track(TrackEvent("unlock", TrackType.CLICK, mapOf("vin" to "x"), 1L))
        val t = parseNativeObject(ch.callsOf(NativeModuleNames.TRACKER, "track").single().params)
        assertEquals("click", t["type"].asString())
        assertEquals("x", (t["params"] as JsonObject)["vin"].asString())
    }

    @Test
    fun fileAndNavigator() {
        val ch = FakeNativeChannel().onSync("KRFilesModule.exists") { "0" }.onSync("KRFilesModule.list") { """["a","b"]""" }
        val fs = NativeFileSystem(ch)
        assertNull(fs.readText("/x"))
        assertEquals(listOf("a", "b"), fs.list("/d"))
        assertFalse(ch.callsOf(NativeModuleNames.FILE, "readText").isNotEmpty())
        ChannelNavigator(ch).navigate(NavCommand.Push(3, RouteEntry("e1", "native/profile", mapOf("id" to 1, "none" to null)), RouteTransition.BOTTOM))
        val nav = parseNativeObject(ch.callsOf(NativeModuleNames.SYSTEM, "navigate").single().params)
        assertEquals("push,3,e1,native/profile,bottom", listOf("op", "seq", "id", "page", "transition").joinToString(",") { nav[it].asString().orEmpty() })
        assertEquals("""{"id":1}""", nav["params"].toString())
    }
}
