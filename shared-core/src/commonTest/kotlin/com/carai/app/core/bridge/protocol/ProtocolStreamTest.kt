package com.carai.app.core.bridge.protocol

import com.carai.app.core.bridge.ChannelLogSink
import com.carai.app.core.bridge.ChannelNavigator
import com.carai.app.core.bridge.FakeNativeChannel
import com.carai.app.core.bridge.NativeCipherService
import com.carai.app.core.bridge.NativeHomeWidgetService
import com.carai.app.core.bridge.NativeHttpEngine
import com.carai.app.core.bridge.NativeMediaLibrary
import com.carai.app.core.bridge.NativeMediaPicker
import com.carai.app.core.bridge.NativeSocketEngine
import com.carai.app.core.bridge.NativeSqlEngine
import com.carai.app.core.bridge.NativeSystemService
import com.carai.app.core.bridge.parseNativeObject
import com.carai.app.core.crypto.AesMode
import com.carai.app.core.crypto.CryptoException
import com.carai.app.core.db.DatabaseException
import com.carai.app.core.db.Sql
import com.carai.app.core.lifecycle.MemoryLevel
import com.carai.app.core.log.LogLevel
import com.carai.app.core.media.MediaException
import com.carai.app.core.media.PickOptions
import com.carai.app.core.media.VideoPickOptions
import com.carai.app.core.net.BodySink
import com.carai.app.core.net.HttpMethod
import com.carai.app.core.net.HttpRequest
import com.carai.app.core.net.MultipartPart
import com.carai.app.core.net.NetworkException
import com.carai.app.core.net.socket.SocketEvent
import com.carai.app.core.net.socket.SocketRequest
import com.carai.app.core.platform.AppShortcut
import com.carai.app.core.platform.NetworkType
import com.carai.app.core.platform.SystemState
import com.carai.app.core.router.NavCommand
import com.carai.app.core.router.RouteEntry
import com.carai.app.core.router.RouteTransition
import com.carai.app.core.widget.HomeWidgetContent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** 多次回调、对象数组的协议：样例能走通；原生不按协议来时明确失败，不会一直等 */
class ProtocolStreamTest {
    private fun assertSent(channel: FakeNativeChannel, sample: String) = assertEquals(parseNativeObject(sample), parseNativeObject(channel.calls.last().params))

    private fun http(vararg events: String) = NativeHttpEngine(FakeNativeChannel().onAsync("KRHttpModule.request") { _, emit -> events.forEach(emit) })

    @Test
    fun httpSample() = runTest {
        val channel = HttpSamples.channel()
        val progress = mutableListOf<Long>()
        val headers = mutableListOf<Map<String, String>>()
        val chunks = mutableListOf<String>()
        val sink = BodySink(onHeaders = { headers += it }, onChunk = { chunks += it.decodeToString() })
        val r = NativeHttpEngine(channel).execute(HttpRequest(HttpMethod.POST, "https://example.com/a", onProgress = { progress += it.total }, sink = sink))
        assertEquals(listOf("200", "ok", "/d/a.zip", "text/plain"), listOf(r.status.toString(), r.body.decodeToString(), r.savedPath, r.headers["Content-Type"]))
        assertEquals(listOf(10L), progress)
        assertEquals(listOf("ok"), chunks)
        assertEquals(listOf(mapOf("Content-Type" to "text/plain")), headers)
    }

    /** 值为 null 的键不能发给原生：Android 靠「有没有这个键」判断是不是上传 */
    @Test
    fun httpOmitsAbsentFields() = runTest {
        val channel = HttpSamples.channel()
        val engine = NativeHttpEngine(channel)
        engine.execute(HttpRequest(HttpMethod.GET, "https://example.com"))
        assertEquals(setOf("id", "method", "url", "headers", "timeout", "progress", "stream"), parseNativeObject(channel.calls.last().params).keys)
        engine.execute(HttpRequest(HttpMethod.POST, "https://example.com", multipart = listOf(MultipartPart.field("a", "1"))))
        assertEquals("""[{"name":"a","value":"1"}]""", parseNativeObject(channel.calls.last().params)["multipart"].toString())
    }

    @Test
    fun httpFailuresAndBrokenEvents() = runTest {
        val get = HttpRequest(HttpMethod.GET, "https://example.com")
        assertEquals(false, assertFailsWith<NetworkException> { http(HttpSamples.REQUEST_ERROR).execute(get) }.retryable, "证书错误重试也没用")
        listOf("not json", """{"event":"done"}""", """{"event":"complete","headers":{},"bodyBase64":""}""", """{"event":"progress","bytes":"many"}""").forEach {
            assertFailsWith<NetworkException>(it) { http(it).execute(get) }
        }
    }

    @Test
    fun socketSampleAndBrokenEvent() {
        fun events(channel: FakeNativeChannel) = mutableListOf<SocketEvent>().also { all -> NativeSocketEngine(channel).open(SocketRequest("wss://example.com")) { all += it } }
        assertEquals(listOf(SocketEvent.Open, SocketEvent.Text("hi"), SocketEvent.Closed(4001, "auth")), events(SocketSamples.channel()))
        val broken = events(FakeNativeChannel().onAsync("KRSocketModule.open") { _, emit -> emit("""{"event":"progress","type":"text"}"""); emit(SocketSamples.OPEN_TEXT) })
        assertTrue(broken.single() is SocketEvent.Failed, "当成断开，由 SocketClient 重连")
    }

    @Test
    fun systemSamples() = runTest {
        val channel = SystemSamples.channel()
        val system = NativeSystemService(channel)
        val states = mutableListOf<SystemState>()
        system.observe { states += it }
        assertEquals(
            SystemState(NetworkType.WIFI, dark = true, language = "zh-Hans-CN", fontScale = 1.15f, reduceMotion = false, screenReader = true, foreground = true, memory = MemoryLevel.LOW),
            states.single(),
        )
        assertTrue(system.openUrl("https://example.com") && system.canOpenUrl("https://example.com") && system.canPinShortcut())
        assertEquals(NetworkType.WIFI, system.networkType())
        system.setShortcuts(listOf(AppShortcut("s1", "回家", "carai://home")))
        assertSent(channel, SystemSamples.SET_SHORTCUTS_PARAMS)
        ChannelNavigator(channel).navigate(NavCommand.Back(3, 1, "e0"))
        assertEquals(parseNativeObject("""{"op":"back","seq":3,"delta":1,"from":"e0"}"""), parseNativeObject(channel.calls.last().params))
        ChannelNavigator(channel).navigate(NavCommand.Push(3, RouteEntry("e1", "native/profile", mapOf("id" to 1)), RouteTransition.SLIDE))
        assertEquals(setOf("op", "seq", "id", "page", "params", "transition"), parseNativeObject(channel.calls.last().params).keys)
        ChannelLogSink(channel).log(LogLevel.INFO, "App", "hi", null)
        assertSent(channel, SystemSamples.LOG_PARAMS)
    }

    /** 一条坏事件不能让订阅停掉，否则断网、深色切换再也收不到 */
    @Test
    fun observeSurvivesBrokenEvents() {
        val states = mutableListOf<SystemState>()
        val channel = FakeNativeChannel().onAsync("KRSystemModule.observe") { _, emit -> emit("""{"event":"progress","network":1}"""); emit("oops"); emit(SystemSamples.OBSERVE_CHANGED) }
        NativeSystemService(channel).observe { states += it }
        assertEquals(1, states.size)
    }

    @Test
    fun mediaSamples() = runTest {
        val channel = MediaSamples.channel()
        val picker = NativeMediaPicker(channel)
        assertEquals("/c/1.jpg", picker.pickImages(PickOptions(maxCount = 3)).single().path)
        assertEquals(9_000, picker.pickVideos(VideoPickOptions()).single().durationMs)
        assertTrue(picker.saveToAlbum("/a.jpg"))
        assertSent(channel, MediaSamples.SAVE_TO_ALBUM_PARAMS)
    }

    @Test
    fun mediaLibrarySamples() = runTest {
        val channel = MediaSamples.channel()
        val library = NativeMediaLibrary(channel)
        val albums = library.albums(images = true, videos = true)
        assertEquals(12, albums.albums.single().count)
        assertTrue(albums.limited)
        assertSent(channel, MediaSamples.ALBUMS_PARAMS)
        val video = library.assets("", images = true, videos = true, offset = 0, limit = 60).single()
        assertSent(channel, MediaSamples.ALBUM_ITEMS_PARAMS)
        assertTrue(video.isVideo)
        assertEquals("/p/a.jpg", library.export(video, PickOptions(), 104_857_600).preview)
        assertSent(channel, MediaSamples.EXPORT_ITEM_PARAMS)
        library.chooseMore()
        val old = FakeNativeChannel().onAsync("KRMediaModule.albums") { _, emit -> emit("""{"ok":false,"code":"unsupported","message":""}""") }
        assertEquals("unsupported", assertFailsWith<MediaException> { NativeMediaLibrary(old).albums(images = true, videos = false) }.code)
    }

    @Test
    fun databaseSamples() = runTest {
        val channel = DatabaseSamples.channel()
        val db = NativeSqlEngine(channel)
        assertEquals("""[{"id":"a","n":2}]""", db.query("app", Sql("SELECT id FROM t WHERE n > ?", listOf(1))).toString().replace(" ", ""))
        assertSent(channel, DatabaseSamples.QUERY_PARAMS)
        db.batch("app", listOf(Sql("DELETE FROM t WHERE id = ?", listOf("a"))))
        assertSent(channel, DatabaseSamples.BATCH_PARAMS)
        // 以前会当成查不到数据
        assertFailsWith<DatabaseException> { NativeSqlEngine(FakeNativeChannel().onAsync("KRDatabaseModule.query") { _, emit -> emit("""{"ok":true}""") }).query("app", Sql("SELECT 1")) }
    }

    @Test
    fun cryptoSamplesAndMissingData() {
        val channel = CryptoSamples.channel()
        assertContentEquals("ok".encodeToByteArray(), NativeCipherService(channel).aesEncrypt(AesMode.GCM, "key".encodeToByteArray(), "iv".encodeToByteArray(), "ok".encodeToByteArray()))
        assertSent(channel, CryptoSamples.AES_ENCRYPT_PARAMS)
        assertFailsWith<CryptoException>("不能把空内容当成随机数") { NativeCipherService(FakeNativeChannel().onSync("KRCryptoModule.randomBytes") { """{"ok":true}""" }).randomBytes(16) }
    }

    @Test
    fun widgetSample() {
        val channel = FakeNativeChannel()
        NativeHomeWidgetService(channel).update("vehicle", HomeWidgetContent("我的座驾", "486", "km", 72, "72%", "已上锁", "更新于 10:32", "", "carai://home"))
        assertSent(channel, WidgetSamples.UPDATE_PARAMS)
    }
}
