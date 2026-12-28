package com.carai.app.core

import com.carai.app.core.storage.AccountStores
import com.carai.app.core.notify.NotifyChannel
import com.carai.app.core.platform.AppShortcut
import com.carai.app.core.bridge.FakeNativeChannel
import com.carai.app.core.bridge.NativeCodeScanner
import com.carai.app.core.bridge.NativeMediaPicker
import com.carai.app.core.bridge.NativeNotificationService
import com.carai.app.core.bridge.NativeSecureStore
import com.carai.app.core.bridge.NativeSocketEngine
import com.carai.app.core.bridge.NativeSqlEngine
import com.carai.app.core.bridge.NativeSystemService
import com.carai.app.core.bridge.parseNativeObject
import com.carai.app.core.config.ConfigBase
import com.carai.app.core.config.ConfigKey
import com.carai.app.core.config.RemoteConfig
import com.carai.app.core.db.Database
import com.carai.app.core.db.DatabaseException
import com.carai.app.core.db.FakeSqlEngine
import com.carai.app.core.db.sql
import com.carai.app.core.json.asString
import com.carai.app.core.lifecycle.AppLifecycle
import com.carai.app.core.net.HttpClient
import com.carai.app.core.net.HttpConfig
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.net.NetworkMonitor
import com.carai.app.core.net.socket.FakeSocketEngine
import com.carai.app.core.net.socket.SocketClient
import com.carai.app.core.net.socket.SocketEvent
import com.carai.app.core.net.socket.SocketRequest
import com.carai.app.core.net.socket.SocketState
import com.carai.app.core.notify.LocalNotification
import com.carai.app.core.notify.NotifyException
import com.carai.app.core.perf.PerfHttpInterceptor
import com.carai.app.core.perf.PerfMonitor
import com.carai.app.core.permission.FakePermissionService
import com.carai.app.core.platform.NetworkType
import com.carai.app.core.recent.DraftBox
import com.carai.app.core.recent.RecentList
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.errorOrNull
import com.carai.app.core.result.getOrNull
import com.carai.app.core.scan.FakeCodeScanner
import com.carai.app.core.scan.ScanContent
import com.carai.app.core.storage.InMemoryKeyValueStoreFactory
import com.carai.app.core.time.FixedClock
import com.carai.app.core.update.UpdateChecker
import com.carai.app.core.update.UpdateInfo
import com.carai.app.core.update.UpdateState
import com.carai.app.core.update.Versions
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 安全存储 / 通知 / 扫码 / 长连接 / 数据库 / 远程配置 / 升级 / 性能 / 历史与草稿 */
@OptIn(ExperimentalCoroutinesApi::class)
class PlatformExtTest {
    private val clock = FixedClock(Instant.parse("2026-12-10T00:00:00Z"))
    private val kv = InMemoryKeyValueStoreFactory().open("t")

    // ---- 原生协议

    @Test
    fun secureProtocol() {
        val data = HashMap<String, String>()
        val ch = FakeNativeChannel()
            .onSync("KRSecureModule.put") { p -> parseNativeObject(p).let { data[it["key"].asString()!!] = it["value"].asString()!! }; """{"ok":true}""" }
            .onSync("KRSecureModule.get") { p -> data[parseNativeObject(p)["key"].asString()]?.let { """{"ok":true,"value":"$it"}""" } ?: """{"ok":false}""" }
        val s = NativeSecureStore(ch)
        assertNull(s.get("k"))
        assertTrue(s.put("k", "v"))
        assertEquals("v", s.get("k"))
        // 原生没实现（返回空串）时按失败处理，调用方会退回普通存储
        assertFalse(NativeSecureStore(FakeNativeChannel()).put("k", "v"))
    }

    @Test
    fun pushAndScanProtocol() = runTest {
        val ch = FakeNativeChannel()
            .onAsync("KRPushModule.register") { _, emit -> emit("""{"ok":false,"code":"not_configured","message":"未接入推送"}""") }
            .onAsync("KRScanModule.scan") { _, emit -> emit("""{"ok":false,"code":"cancelled"}""") }
            .onAsync("KRMediaModule.saveToAlbum") { _, emit -> emit("""{"ok":true}""") }
        val push = NativeNotificationService(ch)
        assertEquals("not_configured", assertFailsWith<NotifyException> { push.registerPush() }.code)
        push.show(LocalNotification("1", "标题", "内容", link = "carai://home"))
        val p = parseNativeObject(ch.callsOf("KRPushModule", "show").single().params)
        assertEquals("service", p["channel"].asString())
        assertEquals("carai://home", p["link"].asString())
        assertNull(NativeCodeScanner(ch).scan())
        assertTrue(NativeMediaPicker(ch).saveToAlbum("/a.jpg"))
        NativeSystemService(ch).setBrightness(null)
        assertEquals(-1.0, parseNativeObject(ch.callsOf("KRSystemModule", "setBrightness").single().params)["value"].asString()?.toDouble())
    }

    @Test
    fun shortcutAndProgressProtocol() = runTest {
        val ch = FakeNativeChannel()
            .onAsync("KRSystemModule.setShortcuts") { _, emit -> emit("""{"ok":true}""") }
            .onAsync("KRSystemModule.pinShortcut") { _, emit -> emit("""{"ok":false,"code":"unsupported","message":"当前桌面不支持"}""") }
        val system = NativeSystemService(ch)
        val item = AppShortcut("s1", "回家", "carai://scenes?run=s1")
        assertTrue(system.setShortcuts(listOf(item)).isSuccess)
        assertEquals("""{"items":[{"id":"s1","title":"回家","link":"carai://scenes?run=s1"}]}""", ch.callsOf("KRSystemModule", "setShortcuts").single().params)
        assertEquals("unsupported", (system.pinShortcut(item).errorOrNull() as AppError.Platform).code)

        val push = NativeNotificationService(ch)
        push.show(LocalNotification("c", "正在充电 62%", "", NotifyChannel.PROGRESS, progress = 162))
        push.show(LocalNotification("d", "普通", ""))
        val (progress, plain) = ch.callsOf("KRPushModule", "show").map { parseNativeObject(it.params)["progress"].asString() }
        assertEquals("100", progress)
        assertNull(plain)
    }

    @Test
    fun socketProtocol() {
        lateinit var emit: (String) -> Unit
        val ch = FakeNativeChannel().onAsync("KRSocketModule.open") { _, e -> emit = e }
        val events = mutableListOf<SocketEvent>()
        val c = NativeSocketEngine(ch).open(SocketRequest("wss://x", mapOf("A" to "1"))) { events += it }
        emit("""{"event":"progress","type":"open"}""")
        emit("""{"event":"progress","type":"text","text":"hi"}""")
        c.send("yo")
        emit("""{"event":"complete","code":4001,"reason":"auth"}""")
        assertEquals(listOf(SocketEvent.Open, SocketEvent.Text("hi"), SocketEvent.Closed(4001, "auth")), events)
        val id = parseNativeObject(ch.callsOf("KRSocketModule", "open").single().params)["id"].asString()
        assertEquals(id, parseNativeObject(ch.callsOf("KRSocketModule", "send").single().params)["id"].asString())
    }

    @Test
    fun databaseProtocolAndMigration() = runTest {
        val ch = FakeNativeChannel()
            .onAsync("KRDatabaseModule.query") { p, emit ->
                assertEquals("""["a",null,1]""", parseNativeObject(p)["args"].toString())
                emit("""{"ok":true,"rows":[{"id":"1","n":2}]}""")
            }
            .onAsync("KRDatabaseModule.batch") { _, emit -> emit("""{"ok":false,"code":"sql","message":"no such table"}""") }
        val engine = NativeSqlEngine(ch)
        assertEquals("2", engine.query("d", sql("SELECT ?,?,?", "a", null, true)).single()["n"].asString())
        assertFailsWith<DatabaseException> { engine.batch("d", listOf(sql("X"))) }

        val fake = FakeSqlEngine()
        val v1 = listOf(sql("CREATE TABLE a(id)"))
        val v2 = listOf(sql("ALTER TABLE a ADD b"))
        Database(fake, "d", listOf(v1)).execute("INSERT INTO a VALUES(?)", 1)
        // 升级只跑新增的；再开一次什么都不跑
        Database(fake, "d", listOf(v1, v2)).query("SELECT * FROM a") { it }
        Database(fake, "d", listOf(v1, v2)).query("SELECT * FROM a") { it }
        assertEquals(listOf("CREATE TABLE a(id)", "INSERT INTO a VALUES(?)", "ALTER TABLE a ADD b"), fake.executed.map { it.sql })
    }

    // ---- 长连接

    private class SocketFixture(val scope: TestScope, clock: FixedClock) {
        val engine = FakeSocketEngine()
        val session = MutableStateFlow<String?>("u1")
        val lifecycle = AppLifecycle(clock)
        val network = NetworkMonitor()
        val client = SocketClient(engine, session, lifecycle, network) { SocketRequest("wss://x") }
        val job = client.start(scope)
        init { scope.runCurrent() }
    }

    @Test
    fun socketReconnectsWithBackoffAndHeartbeat() = runTest {
        val f = SocketFixture(this, clock)
        val got = mutableListOf<String>()
        val collector = launch { f.client.messages.collect { got += it } }
        runCurrent()
        assertEquals(SocketState.CONNECTED, f.client.state.value)
        f.engine.last.emit(SocketEvent.Text("a")); runCurrent()
        assertEquals(listOf("a"), got)

        // 有回应的心跳不断线；没有回应判定断开
        advanceTimeBy(30_001)
        assertEquals(1, f.engine.last.sent.size)
        f.engine.last.emit(SocketEvent.Text("pong")); runCurrent()
        advanceTimeBy(30_001 + 10_001)
        assertTrue(f.engine.connections[0].closed)
        assertEquals(SocketState.WAITING, f.client.state.value)
        assertFalse(f.client.send("x"))
        advanceTimeBy(1_001)
        assertEquals(2, f.engine.connections.size)

        // 连上就断、没收到过消息：间隔逐次变长（1s → 2s → 4s，抖动最多缩短 20%）
        f.engine.last.emit(SocketEvent.Closed(1011)); runCurrent()
        advanceTimeBy(1_500)
        assertEquals(2, f.engine.connections.size)
        advanceTimeBy(501)
        assertEquals(3, f.engine.connections.size)
        f.engine.last.emit(SocketEvent.Closed(1011)); runCurrent()
        advanceTimeBy(3_100)
        assertEquals(3, f.engine.connections.size)
        advanceTimeBy(901)
        assertEquals(4, f.engine.connections.size)
        collector.cancel(); f.job.cancel()
    }

    @Test
    fun socketFollowsSessionLifecycleAndNetwork() = runTest {
        val f = SocketFixture(this, clock)
        // 短暂切后台不断开
        f.lifecycle.update(false); advanceTimeBy(10_000)
        f.lifecycle.update(true); runCurrent()
        assertEquals(1, f.engine.connections.size)
        assertFalse(f.engine.last.closed)
        // 停留超过宽限时间断开，回来重连
        f.lifecycle.update(false); advanceTimeBy(30_001)
        assertTrue(f.engine.last.closed)
        assertEquals(SocketState.IDLE, f.client.state.value)
        f.lifecycle.update(true); runCurrent()
        assertEquals(2, f.engine.connections.size)
        // 断网、换账号
        f.network.update(NetworkType.NONE); runCurrent()
        assertEquals(SocketState.IDLE, f.client.state.value)
        f.network.update(NetworkType.WIFI); runCurrent()
        f.session.value = "u2"; runCurrent()
        assertEquals(4, f.engine.connections.size)
        // 服务端拒绝：不再重试，直到会话变化
        f.engine.last.emit(SocketEvent.Closed(4001)); runCurrent()
        assertEquals(SocketState.REJECTED, f.client.state.value)
        advanceTimeBy(600_000)
        assertEquals(4, f.engine.connections.size)
        f.session.value = null; runCurrent()
        assertEquals(SocketState.IDLE, f.client.state.value)
        f.job.cancel()
    }

    // ---- 扫码、保存

    @Test
    fun scanContentAndPermission() = runTest {
        assertIs<ScanContent.Link>(ScanContent.parse(" carai://home "))
        assertEquals("LSVAA4182E2184847", (ScanContent.parse("lsvaa4182e2184847") as ScanContent.Vin).raw)
        assertIs<ScanContent.Text>(ScanContent.parse("LSVAA4182E218484O"))
        val denied = CoreGraph.forTest(permissionService = FakePermissionService(grantOnRequest = false))
        assertIs<AppError.PermissionDenied>(denied.scanner.scan().errorOrNull())
        val cancelled = CoreGraph.forTest(codeScanner = FakeCodeScanner(null))
        assertIs<AppError.Cancelled>(cancelled.scanner.scan().errorOrNull())
        assertIs<ScanContent.Link>(CoreGraph.forTest().scanner.scan().getOrNull())
    }

    // ---- 配置、升级

    @Test
    fun remoteConfig() = runTest {
        val flag = ConfigKey.bool("f", false)
        val num = ConfigKey.int("n", 3)
        var calls = 0
        var body: AppResult<JsonObject> = AppResult.Success(JsonObject(mapOf("f" to JsonPrimitive(true), "n" to JsonPrimitive("oops"))))
        fun config() = RemoteConfig(kv, clock, overridable = true) { calls++; body }
        val c = config()
        assertFalse(c[flag])
        assertTrue(c.refresh())
        assertTrue(c[flag])
        assertEquals(3, c[num])
        c.refresh(minIntervalMs = 60_000)
        assertEquals(1, calls)
        // 重启后立即可用，请求失败沿用旧值
        body = AppResult.Failure(AppError.Network("x"))
        val next = config()
        assertFalse(next.refresh())
        assertTrue(next[flag])
        next.override("f", "false")
        assertFalse(config()[flag])
        next.override("f", null)
        assertTrue(next[flag])
        // 正式包不认本地覆盖
        next.override("f", "false")
        assertTrue(RemoteConfig(kv, clock, overridable = false) { body }[flag])
    }

    /** 一打开就崩溃时退回能用的配置；有问题的那份不再采用，直到服务端改了内容 */
    @Test
    fun badConfigFallsBack() = runTest {
        val n = ConfigKey.int("n", 0)
        fun body(value: Int) = JsonObject(mapOf("n" to JsonPrimitive(value)))
        var remote = body(1)
        fun config(base: ConfigBase = ConfigBase.LATEST) = RemoteConfig(kv, clock, overridable = false, base) { AppResult.Success(remote) }
        config().refresh()
        config().markVerified()
        remote = body(2)
        val running = config()
        running.refresh()
        running.markVerified()
        assertEquals(1, config(ConfigBase.VERIFIED)[n], "运行中途拿到的还没经过启动考验，不算验证过")
        val next = config()
        next.refresh()
        assertEquals(1, next[n], "有问题的那份不再采用")
        assertEquals(0, config(ConfigBase.DEFAULTS)[n])
        remote = body(3)
        next.refresh()
        assertEquals(3, next[n], "服务端改过就用新的")
        config(ConfigBase.VERIFIED)
        clock.advanceMillis(25 * 3_600_000L)
        assertTrue(config().refresh())
        assertEquals(3, config()[n], "过了 24 小时再给一次机会")
    }

    @Test
    fun updateRules() {
        assertTrue(Versions.compare("1.10.0", "1.9.9") > 0)
        assertEquals(0, Versions.compare("1.2", "v1.2.0-beta"))
        val u = UpdateChecker(kv, clock, "1.2.0")
        val info = UpdateInfo(latest = "1.3.0", minSupported = "1.0.0", url = "https://x")
        assertIs<UpdateState.Available>(u.check(info))
        assertIs<UpdateState.Required>(u.check(info.copy(minSupported = "1.2.1")))
        assertIs<UpdateState.UpToDate>(u.check(info.copy(latest = "1.2.0")))
        assertIs<UpdateState.UpToDate>(u.check(info.copy(url = "")))
        assertTrue(u.shouldRemind(info))
        u.postpone(info)
        assertFalse(u.shouldRemind(info))
        assertTrue(u.shouldRemind(info.copy(latest = "1.4.0")))
        clock.advanceMillis(3L * 24 * 3600_000)
        assertTrue(u.shouldRemind(info))
    }

    // ---- 性能

    @Test
    fun perf() = runTest {
        val sent = mutableListOf<Pair<String, Map<String, Any?>>>()
        val perf = PerfMonitor(clock) { n, p -> sent += n to p }
        perf.onLaunch(clock.nowMillis())
        clock.advanceMillis(800)
        perf.onFirstScreen(); perf.onFirstScreen()
        assertEquals(listOf("perf_startup" to mapOf<String, Any?>("duration" to 800L)), sent.toList())
        val t = perf.trace("bind")
        clock.advanceMillis(100); t.mark("ocr"); clock.advanceMillis(50); t.stop()
        assertEquals(mapOf<String, Any?>("ocr_ms" to 100L, "duration" to 150L), sent.last().second)

        assertEquals("/v1/posts/{id}/comments", PerfHttpInterceptor.template("https://a.b/v1/posts/123/comments?x=1"))
        val engine = MockHttpEngine().on(null, "/") { if ("slow" in it.url) clock.advanceMillis(5_000); MockHttpEngine.json(200, "\"\"") }
        val http = HttpClient(engine, HttpConfig(), listOf(PerfHttpInterceptor(perf, clock)))
        val before = sent.size
        http.get<String>("https://a/fast"); http.get<String>("https://a/slow")
        assertEquals(before + 1, sent.size)
        assertEquals("GET /slow", sent.last().second["api"])
    }

    // ---- 历史与草稿

    @Test
    fun recentAndDrafts() {
        val r = RecentList(kv, "s", max = 2)
        listOf("a", "b", " A ", "").forEach(r::add)
        assertEquals(listOf("A", "b"), r.items.value)
        assertEquals(listOf("A", "b"), RecentList(kv, "s").items.value)
        r.clear()
        assertTrue(RecentList(kv, "s").items.value.isEmpty())

        var uid: String? = "u1"
        val d = DraftBox(AccountStores(InMemoryKeyValueStoreFactory()::open) { uid }, clock, maxAgeMs = 1_000)
        val ser = ListSerializer(String.serializer())
        d.save("post", listOf("x"), ser)
        assertEquals(listOf("x"), d.load("post", ser))
        assertNull(d.load("post", Int.serializer()))
        uid = "u2"
        assertNull(d.load("post", ser))
        uid = "u1"
        clock.advanceMillis(1_001)
        assertNull(d.load("post", ser))
    }
}
