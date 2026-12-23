package com.carai.app.core

import com.carai.app.core.crypto.Digest
import com.carai.app.core.env.AppEnvironment
import com.carai.app.core.env.EnvIds
import com.carai.app.core.env.EnvironmentManager
import com.carai.app.core.json.asInt
import com.carai.app.core.json.asString
import com.carai.app.core.json.parseJsonOrNull
import com.carai.app.core.json.path
import com.carai.app.core.json.toJsonElement
import com.carai.app.core.json.toKotlin
import com.carai.app.core.location.CoordinateConverter
import com.carai.app.core.location.FakeLocationProvider
import com.carai.app.core.location.LocationService
import com.carai.app.core.mask.Masker
import com.carai.app.core.net.HttpConfig
import com.carai.app.core.net.HttpMethod
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.net.MultipartPart
import com.carai.app.core.net.TransferProgress
import com.carai.app.core.permission.FakePermissionService
import com.carai.app.core.permission.Permission
import com.carai.app.core.permission.PermissionManager
import com.carai.app.core.permission.PermissionStatus
import com.carai.app.core.region.BuiltinRegions
import com.carai.app.core.region.findPath
import com.carai.app.core.result.AppError
import com.carai.app.core.result.errorOrNull
import com.carai.app.core.result.getOrNull
import com.carai.app.core.router.RecordingNavigator
import com.carai.app.core.router.RouteDecision
import com.carai.app.core.router.RouteMeta
import com.carai.app.core.router.RouteRequest
import com.carai.app.core.router.AppRouter
import com.carai.app.core.storage.InMemoryKeyValueStore
import com.carai.app.core.theme.ThemeManager
import com.carai.app.core.theme.ThemeMode
import com.carai.app.core.tracker.MemoryTrackerProvider
import com.carai.app.core.tracker.Tracker
import com.carai.app.core.tracker.TrackType
import com.carai.app.core.time.FixedClock
import kotlinx.coroutines.test.runTest
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class CapabilityTest {
    @Test
    fun digestVectors() {
        assertEquals("900150983cd24fb0d6963f7d28e17f72", Digest.md5Hex("abc"))
        assertEquals("d41d8cd98f00b204e9800998ecf8427e", Digest.md5Hex(""))
        assertEquals("a9993e364706816aba3e25717850c26c9cd0d89d", Digest.sha1Hex("abc"))
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", Digest.sha256Hex("abc"))
        assertEquals(
            "248d6a61d20638b8e5c026930c3e6039a33ce45964ff2167f6ecedd419db06c1",
            Digest.sha256Hex("abcdbcdecdefdefgefghfghighijhijkijkljklmklmnlmnomnopnopq"),
        )
        // RFC 4231 test case 2
        assertEquals(
            "5bdcc146bf60754e6a042426089575c75a003f089d2739839dec58b964ec3843",
            Digest.hmacSha256Hex("Jefe", "what do ya want for nothing?"),
        )
    }

    @Test
    fun masker() {
        assertEquals("138****5678", Masker.phone("13812345678"))
        assertEquals("440***********1234", Masker.idCard("440301199001011234"))
        assertEquals("6222********1234", Masker.bankCard("6222 0212 3456 1234"))
        assertEquals("张*", Masker.name("张三"))
        assertEquals("粤B****8", Masker.plate("粤B12348"))
        assertTrue(Masker.email("alice@example.com").startsWith("a"))
        val text = Masker.maskText("手机13812345678，邮箱alice@example.com")
        assertFalse(text.contains("13812345678"))
        assertFalse(text.contains("alice@"))
        val json = parseJsonOrNull("""{"token":"abc","user":{"phone":"13812345678","age":3}}""")!!
        val masked = Masker.maskJson(json)
        assertEquals("***", masked.path("token").asString())
        assertEquals(3, masked.path("user.age").asInt())
        assertFalse(masked.toString().contains("13812345678"))
    }

    @Test
    fun routerInterceptorsAndUrl() {
        val nav = RecordingNavigator()
        val router = AppRouter(nav)
        router.register(RouteMeta("order", extras = mapOf("login" to "1")), RouteMeta("login"))
        var loggedIn = false
        router.addInterceptor { req, meta ->
            if (meta?.extras?.get("login") == "1" && !loggedIn) RouteDecision.Redirect(RouteRequest("login", mapOf("redirect" to req.page)))
            else RouteDecision.Proceed
        }
        assertTrue(router.push("order"))
        assertEquals("login", nav.opened.last().page)
        assertEquals("order", nav.opened.last().params["redirect"])
        loggedIn = true
        assertTrue(router.openUrl("carai://order?id=12&name=%E8%BD%A6"))
        assertEquals(mapOf<String, Any?>("id" to "12", "name" to "车"), nav.opened.last().params)
        assertFalse(router.openUrl("https://x.com"))
        router.addInterceptor { _, _ -> RouteDecision.Reject("no") }
        assertFalse(router.push("order"))
    }

    private val envs = listOf(
        AppEnvironment(EnvIds.PROD, "现网", "https://api.x.com"),
        AppEnvironment(EnvIds.PRE, "预发布", "https://pre.x.com"),
    )

    @Test
    fun environmentSwitchPersists() {
        val kv = InMemoryKeyValueStore()
        val env = EnvironmentManager(kv, envs, EnvIds.PROD, switchable = true)
        var changed: String? = null
        env.addListener { _, new -> changed = new.id }
        assertTrue(env.switchTo(EnvIds.PRE))
        assertEquals(EnvIds.PRE, changed)
        assertEquals("https://pre.x.com", EnvironmentManager(kv, envs, EnvIds.PROD, true).current.value.apiBaseUrl)
        // 正式包忽略已保存的选择且不可切换
        val locked = EnvironmentManager(kv, envs, EnvIds.PROD, switchable = false)
        assertTrue(locked.isProd)
        assertFalse(locked.switchTo(EnvIds.PRE))
    }

    @Test
    fun httpBaseUrlFollowsEnvironmentAndUploadDownload() = runTest {
        val kv = InMemoryKeyValueStore()
        val env = EnvironmentManager(kv, envs, EnvIds.PROD, switchable = true)
        val engine = MockHttpEngine()
            .on(HttpMethod.GET, "/ping") { MockHttpEngine.text(200, "pong") }
            .on(HttpMethod.POST, "/upload") { MockHttpEngine.json(200, """{"url":"u"}""") }
            .on(HttpMethod.GET, "/file.bin") { MockHttpEngine.text(200, "0123456789") }
        val client = CoreGraph.forTest(httpEngine = engine)
            .httpClient(HttpConfig(baseUrl = "", baseUrlProvider = { env.current.value.apiBaseUrl }))
        client.get<String>("/ping")
        env.switchTo(EnvIds.PRE)
        client.get<String>("/ping")
        assertEquals(listOf("https://api.x.com/ping", "https://pre.x.com/ping"), engine.requests.map { it.url })

        val progress = mutableListOf<TransferProgress>()
        val up = client.upload("/upload", listOf(MultipartPart.field("a", "1"), MultipartPart.file("file", "/tmp/a.jpg")), onProgress = { progress += it })
        assertEquals(200, up.getOrNull()?.status)
        assertTrue(engine.requests.last().isUpload)
        assertEquals(1f, progress.last().fraction)

        val saved = client.download("/file.bin", "/cache/file.bin")
        assertEquals("/cache/file.bin", saved.getOrNull())
    }

    @Test
    fun trackerFansOutWithCommonParams() {
        val mem = MemoryTrackerProvider()
        val tracker = Tracker(FixedClock(kotlinx.datetime.Instant.fromEpochMilliseconds(1000)), listOf(mem))
        tracker.putCommonParams(mapOf("env" to "pre"))
        tracker.click("btn_unlock", mapOf("vin" to "x"))
        tracker.pageView("home")
        assertEquals(2, mem.events.size)
        assertEquals(TrackType.CLICK, mem.events[0].type)
        assertEquals("pre", mem.commonParams["env"])
        tracker.enabled = false
        tracker.track("ignored")
        assertEquals(2, mem.events.size)
    }

    @Test
    fun permissionsAndLocation() = runTest {
        val fake = FakePermissionService()
        val pm = PermissionManager(fake)
        assertTrue(pm.require(Permission.CAMERA).getOrNull() != null)
        fake.grantOnRequest = false
        fake.statuses.clear()
        val err = pm.require(Permission.LOCATION).errorOrNull()
        assertIs<AppError.PermissionDenied>(err)
        fake.statuses[Permission.LOCATION] = PermissionStatus.PERMANENTLY_DENIED
        assertTrue((pm.require(Permission.LOCATION).errorOrNull() as AppError.PermissionDenied).permanent)

        fake.statuses[Permission.LOCATION] = PermissionStatus.GRANTED
        val loc = LocationService(FakeLocationProvider(), pm).current().getOrNull()
        assertTrue(loc != null && abs(loc.latitude - 22.54) < 0.1)
    }

    @Test
    fun coordinateConversionRoundTrip() {
        val (gLat, gLng) = CoordinateConverter.wgs84ToGcj02(39.908, 116.397)
        assertTrue(abs(gLat - 39.908) > 1e-4) // 有偏移
        val (wLat, wLng) = CoordinateConverter.gcj02ToWgs84(gLat, gLng)
        assertTrue(abs(wLat - 39.908) < 1e-4 && abs(wLng - 116.397) < 1e-4)
        val d = CoordinateConverter.distanceMeters(39.908, 116.397, 39.918, 116.397)
        assertTrue(d in 1000.0..1300.0)
        assertTrue(CoordinateConverter.outOfChina(51.5, -0.1))
    }

    @Test
    fun jsonExt() {
        val e = parseJsonOrNull("""{"a":{"b":[{"c":"x"},{"c":"y"}]},"n":5}""")!!
        assertEquals("y", e.path("a.b[1].c").asString())
        assertEquals(5, e.path("n").asInt())
        val back = mapOf("k" to listOf(1, "two", null), "b" to true).toJsonElement().toKotlin()
        assertEquals(mapOf("k" to listOf(1L, "two", null), "b" to true), back)
    }

    @Test
    fun themeModeResolvesAndPersists() {
        val kv = InMemoryKeyValueStore()
        val t = ThemeManager(kv, systemDark = true)
        assertTrue(t.isDark.value)
        t.setMode(ThemeMode.LIGHT)
        assertFalse(t.isDark.value)
        assertEquals(ThemeMode.LIGHT, ThemeManager(kv, systemDark = true).mode.value)
        t.setMode(ThemeMode.SYSTEM)
        t.onSystemDarkChanged(false)
        assertFalse(t.isDark.value)
    }

    @Test
    fun regions() {
        val all = BuiltinRegions.all
        assertEquals(34, all.size)
        val path = all.findPath(listOf("广东省", "深圳市", "南山区"))
        assertEquals(3, path.size)
        assertEquals("44", path[0].code)
    }
}
