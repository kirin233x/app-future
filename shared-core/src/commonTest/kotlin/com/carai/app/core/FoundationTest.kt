package com.carai.app.core

import com.carai.app.core.biometric.BiometricAuth
import com.carai.app.core.biometric.BiometricAvailability
import com.carai.app.core.biometric.BiometricType
import com.carai.app.core.biometric.BiometricOutcome
import com.carai.app.core.biometric.FakeBiometricService
import com.carai.app.core.bridge.FakeNativeChannel
import com.carai.app.core.bridge.NativeBiometricService
import com.carai.app.core.bridge.NativeMediaPicker
import com.carai.app.core.bridge.NativeSystemService
import com.carai.app.core.bridge.parseNativeObject
import com.carai.app.core.cache.CachePolicy
import com.carai.app.core.cache.CacheStore
import com.carai.app.core.event.EventBus
import com.carai.app.core.json.asString
import com.carai.app.core.location.Geo
import com.carai.app.core.location.MapNavigation
import com.carai.app.core.media.FakeMediaPicker
import com.carai.app.core.media.MediaService
import com.carai.app.core.media.MediaSource
import com.carai.app.core.media.PickOptions
import com.carai.app.core.paging.AppendStatus
import com.carai.app.core.paging.Page
import com.carai.app.core.paging.PageSource
import com.carai.app.core.paging.Paginator
import com.carai.app.core.permission.FakePermissionService
import com.carai.app.core.permission.Permission
import com.carai.app.core.permission.PermissionManager
import com.carai.app.core.permission.PermissionStatus
import com.carai.app.core.platform.HapticType
import com.carai.app.core.platform.NetworkType
import com.carai.app.core.platform.PlatformType
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.storage.InMemoryKeyValueStore
import com.carai.app.core.time.FixedClock
import com.carai.app.core.util.Formats
import com.carai.app.core.util.PollStep
import com.carai.app.core.util.poll
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 第一阶段补的底座能力：分页、缓存、事件、轮询、格式化、地理、系统 / 媒体 / 生物识别协议 */
class FoundationTest {
    private fun TestScope.childScope() = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))

    // ---------------------------------------------------------------- 分页

    @Test
    fun paginatorRefreshLoadMoreEndAndDedupe() = runTest {
        val scope = childScope()
        val data = (1..45).toList()
        val source = PageSource.byPageNumber<Int> { page, size ->
            AppResult.Success(data.drop((page - 1) * size).take(size) + listOfNotNull(if (page == 2) 20 else null)) // 第 2 页混入重复项
        }
        val p = Paginator(scope, pageSize = 20, keyOf = { it }, source = source)
        assertFalse(p.state.value.loaded)
        p.refresh()
        assertTrue(p.state.value.isInitialLoading)
        advanceUntilIdle()
        assertEquals(20, p.state.value.items.size)
        assertEquals(AppendStatus.IDLE, p.state.value.append)

        p.loadMore(); p.loadMore() // 重复调用忽略
        advanceUntilIdle()
        assertEquals(40, p.state.value.items.size, "去重后 40 条")
        p.loadMore()
        advanceUntilIdle()
        assertEquals(45, p.state.value.items.size)
        assertTrue(p.state.value.endReached)

        p.updateItem({ it == 1 }) { 100 }
        assertEquals(100, p.state.value.items.first())
        scope.cancel()
    }

    @Test
    fun paginatorErrorsRetryAndStaleRefresh() = runTest {
        val scope = childScope()
        var failFirst = true
        var failAppend = true
        val p = Paginator(scope, pageSize = 2, source = PageSource { key, _ ->
            delay(100)
            when {
                key == null && failFirst -> { failFirst = false; AppResult.Failure(AppError.Network("x")) }
                key == null -> AppResult.Success(Page(listOf("a", "b"), "2"))
                failAppend -> { failAppend = false; AppResult.Failure(AppError.Network("y")) }
                else -> AppResult.Success(Page(listOf("c"), null))
            }
        })
        p.refresh(); advanceUntilIdle()
        assertTrue(p.state.value.isInitialError)
        p.retry(); advanceUntilIdle()
        assertEquals(listOf("a", "b"), p.state.value.items)

        p.loadMore(); advanceUntilIdle()
        assertEquals(AppendStatus.ERROR, p.state.value.append)
        p.loadMore(); advanceUntilIdle() // 失败后 loadMore 不自动重试
        assertEquals(AppendStatus.ERROR, p.state.value.append)
        p.retry(); advanceUntilIdle()
        assertEquals(listOf("a", "b", "c"), p.state.value.items)
        assertTrue(p.state.value.endReached)

        // 加载更多进行中时刷新：旧结果被丢弃
        p.refresh(); advanceUntilIdle()
        assertEquals(listOf("a", "b"), p.state.value.items)
        p.loadMore()
        p.refresh()
        advanceUntilIdle()
        assertEquals(listOf("a", "b"), p.state.value.items)
        assertEquals(AppendStatus.IDLE, p.state.value.append)
        scope.cancel()
    }

    @Test
    fun paginatorEmpty() = runTest {
        val scope = childScope()
        val p = Paginator(scope, source = PageSource<String> { _, _ -> AppResult.Success(Page(emptyList(), null)) })
        p.refresh(); advanceUntilIdle()
        assertTrue(p.state.value.isEmpty)
        scope.cancel()
    }

    // ---------------------------------------------------------------- 缓存

    @Test
    fun cachePolicies() = runTest {
        val clock = FixedClock(Instant.fromEpochMilliseconds(1_000_000))
        val cache = CacheStore(InMemoryKeyValueStore(), clock)
        val ser = ListSerializer(String.serializer())
        var calls = 0
        val fetch: suspend () -> AppResult<List<String>> = { calls++; AppResult.Success(listOf("n$calls")) }

        // 无缓存：只发网络结果
        val first = cache.load("k", ser, 60_000, CachePolicy.CACHE_THEN_NETWORK, fetch).toList()
        assertEquals(1, first.size)
        assertEquals(listOf("n1"), (first[0] as AppResult.Success).value.value)

        // 有缓存：先缓存后网络
        val second = cache.load("k", ser, 60_000, CachePolicy.CACHE_THEN_NETWORK, fetch).toList()
        assertEquals(2, second.size)
        assertTrue((second[0] as AppResult.Success).value.fromCache)
        assertEquals(listOf("n2"), (second[1] as AppResult.Success).value.value)

        // CACHE_FIRST 未过期不请求
        val third = cache.load("k", ser, 60_000, CachePolicy.CACHE_FIRST, fetch).toList()
        assertEquals(1, third.size); assertEquals(2, calls)
        // 过期后请求
        clock.advanceMillis(61_000)
        assertNull(cache.get("k", ser, 60_000))
        assertNotNull(cache.getEntry("k", ser))
        cache.load("k", ser, 60_000, CachePolicy.CACHE_FIRST, fetch).toList()
        assertEquals(3, calls)

        // 网络失败：缓存 + 失败都发出
        val failed = cache.load("k", ser, 60_000, CachePolicy.CACHE_THEN_NETWORK) { AppResult.Failure(AppError.Network("x")) }.toList()
        assertEquals(2, failed.size); assertIs<AppResult.Failure>(failed[1])

        cache.put("car:1", listOf("a"), ser); cache.put("car:2", listOf("b"), ser)
        cache.removePrefix("car:")
        assertNull(cache.getEntry("car:1", ser))
        assertNotNull(cache.getEntry("k", ser))
    }

    // ---------------------------------------------------------------- 事件 / 轮询

    data class Published(val id: String)

    @Test
    fun eventBusFiltersByType() = runTest {
        val bus = EventBus()
        val scope = childScope()
        val got = mutableListOf<Published>()
        scope.launch { bus.events<Published>().collect { got += it } }
        advanceUntilIdle()
        bus.post("ignored"); bus.post(Published("1"))
        advanceUntilIdle()
        assertEquals(listOf(Published("1")), got)
        scope.cancel()
    }

    @Test
    fun pollDoneFailAndTimeout() = runTest {
        var n = 0
        val done = poll(intervalMs = 1000, timeoutMs = 10_000) { if (++n < 3) PollStep.Continue else PollStep.Done("ok") }
        assertEquals(AppResult.Success("ok"), done)
        val fail = poll<String>(1000, 10_000) { PollStep.Fail(AppError.Business(1, "失败")) }
        assertIs<AppResult.Failure>(fail)
        val timeout = poll<String>(1000, 5_000) { PollStep.Continue }
        assertEquals("timeout", ((timeout as AppResult.Failure).error as AppError.Platform).code)
    }

    // ---------------------------------------------------------------- 格式化 / 地理

    /** 服务端把内部错误当提示返回时，不能原样给用户看 */
    @Test
    fun internalErrorsAreNotShownToUsers() {
        val generic = AppError.Unknown("x").userMessage
        for (raw in listOf("", "kotlin.NullPointerException: Cannot invoke", "You have an error in your SQL syntax", "<html><body>502</body></html>", """{"code":1}""", "connect to https://10.0.0.1:8080 failed")) {
            assertEquals(generic, AppError.Business(1, raw).userMessage, raw)
            assertEquals(generic, AppError.Platform("x", raw).userMessage, raw)
        }
        for (ok in listOf("库存不足", "优惠券已过期，请重新选择", "The coupon has expired.", "[内测] 名额已满")) assertEquals(ok, AppError.Business(1, ok).userMessage)
    }

    @Test
    fun formats() {
        assertEquals("999", Formats.count(999))
        assertEquals("1.2万", Formats.count(12_345))
        assertEquals("1万", Formats.count(10_000))
        assertEquals("赞", Formats.count(0, zero = "赞"))
        assertEquals("¥19.99", Formats.price(1999))
        assertEquals("¥20", Formats.price(2000))
        assertEquals("¥20.00", Formats.price(2000, keepZeroCents = true))
        assertEquals("¥0.05", Formats.price(5))
        assertEquals("860m", Formats.distance(860.4))
        assertEquals("2.3km", Formats.distance(2345.0))
        assertEquals("2km", Formats.distance(2001.0))
        assertEquals("123km", Formats.distance(123_456.0))
        assertEquals("86%", Formats.percent(0.856))
        assertEquals("22.5°C", Formats.temperature(22.5))
        assertEquals("22°C", Formats.temperature(22.0))
        assertEquals("12,346km", Formats.mileage(12345.6))
    }

    @Test
    fun geoBearingAndNavigation() {
        assertTrue(abs(Geo.bearingDegrees(0.0, 0.0, 1.0, 0.0) - 0.0) < 0.01)
        assertTrue(abs(Geo.bearingDegrees(0.0, 0.0, 0.0, 1.0) - 90.0) < 0.01)
        assertTrue(abs(Geo.bearingDegrees(0.0, 0.0, -1.0, 0.0) - 180.0) < 0.01)
        assertEquals("东北", Geo.directionName(44.0))
        assertEquals("北", Geo.directionName(350.0))
        assertEquals(270.0, Geo.relativeBearing(0.0, 90.0))

        val ios = MapNavigation.apps(PlatformType.IOS, 22.5, 113.9, "停车场 B2")
        assertTrue(ios.first().url.startsWith("iosamap://"))
        assertTrue(ios.any { it.id == "apple" })
        assertTrue("dname=%E5%81%9C" in ios.first().url, "名称需要 URL 编码")
        val android = MapNavigation.apps(PlatformType.ANDROID, 22.5, 113.9, "x")
        assertTrue(android.first().url.startsWith("amapuri://"))
        assertTrue(MapNavigation.webFallback(22.5, 113.9, "x").startsWith("https://uri.amap.com/navigation?to=113.9,22.5"))
    }

    // ---------------------------------------------------------------- 媒体 / 生物识别门面

    @Test
    fun mediaServiceCameraPermissionAndCancel() = runTest {
        val perms = FakePermissionService()
        val picker = FakeMediaPicker()
        val media = MediaService(picker, PermissionManager(perms))

        perms.statuses[Permission.CAMERA] = PermissionStatus.PERMANENTLY_DENIED
        assertIs<AppError.PermissionDenied>((media.takePhoto() as AppResult.Failure).error)

        perms.statuses[Permission.CAMERA] = PermissionStatus.GRANTED
        assertTrue(media.takePhoto().isSuccess)
        assertEquals(1, picker.lastOptions!!.maxCount)

        media.pickImages(PickOptions(MediaSource.ALBUM, maxCount = 20, quality = 300))
        assertEquals(9, picker.lastOptions!!.maxCount, "最多 9 张")
        assertEquals(100, picker.lastOptions!!.quality)

        picker.cancel = true
        assertIs<AppError.Cancelled>((media.pickImages() as AppResult.Failure).error)
    }

    @Test
    fun biometricOutcomes() = runTest {
        val svc = FakeBiometricService()
        val auth = BiometricAuth(svc)
        assertTrue(auth.authenticate("解锁").isSuccess)
        assertEquals(listOf("解锁"), svc.reasons)
        svc.outcome = BiometricOutcome("cancelled")
        assertIs<AppError.Cancelled>((auth.authenticate("x") as AppResult.Failure).error)
        svc.outcome = BiometricOutcome("not_available")
        assertEquals("biometric_unavailable", ((auth.authenticate("x") as AppResult.Failure).error as AppError.Platform).code)
    }

    @Test
    fun lockedBiometricIsNotTreatedAsMissing() = runTest {
        val svc = FakeBiometricService(BiometricAvailability(false, BiometricType.NONE, "not_enrolled"), BiometricOutcome("locked"))
        val auth = BiometricAuth(svc)
        assertTrue(auth.authenticateIfEnrolled("解锁").isSuccess)
        assertTrue(svc.reasons.isEmpty())
        for (reason in listOf("locked", "unknown", null)) {
            svc.availability = BiometricAvailability(false, BiometricType.FINGERPRINT, reason)
            assertTrue(auth.authenticateIfEnrolled("解锁") is AppResult.Failure, "$reason")
        }
    }

    // ---------------------------------------------------------------- 原生协议

    @Test
    fun systemMediaBiometricProtocol() = runTest {
        val ch = FakeNativeChannel()
            .onAsync("KRSystemModule.canOpenUrl") { p, emit -> emit("""{"ok":true,"can":${parseNativeObject(p)["url"].asString()!!.startsWith("amapuri")}}""") }
            .onAsync("KRSystemModule.openUrl") { _, emit -> emit("""{"ok":true,"opened":1}""") }
            .onAsync("KRSystemModule.networkType") { _, emit -> emit("""{"ok":true,"type":"cellular"}""") }
            .onAsync("KRMediaModule.pickImages") { p, emit ->
                if (parseNativeObject(p)["source"].asString() == "camera") emit("""{"ok":false,"code":"cancelled"}""")
                else emit("""{"ok":true,"images":[{"path":"/c/1.jpg","width":1080,"height":720,"size":2048,"mimeType":"image/jpeg"},{"path":""}]}""")
            }
            .onAsync("KRBiometricModule.availability") { _, emit -> emit("""{"ok":true,"available":true,"type":"face"}""") }
            .onAsync("KRBiometricModule.authenticate") { _, emit -> emit("""{"ok":false,"code":"locked","message":"locked"}""") }

        val sys = NativeSystemService(ch)
        assertTrue(sys.canOpenUrl("amapuri://x"))
        assertFalse(sys.canOpenUrl("baidumap://x"))
        assertTrue(sys.openUrl("https://a"))
        assertEquals(NetworkType.CELLULAR, sys.networkType())
        sys.vibrate(HapticType.SUCCESS); sys.dial("10086")
        assertEquals("success", parseNativeObject(ch.callsOf("KRSystemModule", "vibrate").single().params)["type"].asString())
        assertEquals("10086", parseNativeObject(ch.callsOf("KRSystemModule", "dial").single().params)["phone"].asString())

        val picker = NativeMediaPicker(ch)
        val images = picker.pickImages(PickOptions(maxCount = 3))
        assertEquals(1, images.size, "path 为空的项被丢弃")
        assertEquals(1080, images[0].width)
        assertEquals("3", parseNativeObject(ch.callsOf("KRMediaModule", "pickImages").first().params)["maxCount"].asString())
        assertTrue(picker.pickImages(PickOptions(MediaSource.CAMERA)).isEmpty())

        val bio = NativeBiometricService(ch)
        assertTrue(bio.availability().available)
        assertEquals("locked", bio.authenticate("x").code)
    }

    @Test
    fun coreGraphWiresNewCapabilities() = runTest {
        val core = CoreGraph.forTest()
        core.cache.put("a", "1", String.serializer())
        assertEquals("1", core.cache.get("a", String.serializer(), 1000))
        assertTrue(core.media.pickImages().isSuccess)
        assertTrue(core.biometric.authenticate("x").isSuccess)
        assertTrue(core.events.post(Published("x")))
        assertEquals(NetworkType.WIFI, core.system.networkType())
    }
}
