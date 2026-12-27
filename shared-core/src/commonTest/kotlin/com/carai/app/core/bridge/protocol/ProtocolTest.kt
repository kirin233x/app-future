package com.carai.app.core.bridge.protocol

import com.carai.app.core.bridge.FakeNativeChannel
import com.carai.app.core.biometric.BiometricType
import com.carai.app.core.bridge.NativeAudioEngine
import com.carai.app.core.bridge.NativeBiometricService
import com.carai.app.core.bridge.NativeChannel
import com.carai.app.core.bridge.NativeCodeScanner
import com.carai.app.core.bridge.NativeDeviceKeyService
import com.carai.app.core.bridge.NativeFileSystem
import com.carai.app.core.bridge.NativeKeyValueStore
import com.carai.app.core.bridge.NativeLocationProvider
import com.carai.app.core.bridge.NativeNotificationService
import com.carai.app.core.bridge.NativePermissionService
import com.carai.app.core.bridge.NativeSecureStore
import com.carai.app.core.bridge.NativeShareService
import com.carai.app.core.bridge.NativeStorageService
import com.carai.app.core.bridge.NativeTrackerProvider
import com.carai.app.core.bridge.parseNativeObject
import com.carai.app.core.location.LocationException
import com.carai.app.core.location.LocationOptions
import com.carai.app.core.permission.Permission
import com.carai.app.core.permission.PermissionStatus
import com.carai.app.core.result.AppError
import com.carai.app.core.result.errorOrNull
import com.carai.app.core.result.getOrNull
import com.carai.app.core.share.ShareChannel
import com.carai.app.core.share.ShareContent
import com.carai.app.core.tracker.TrackEvent
import com.carai.app.core.tracker.TrackType
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** 协议样例和现有实现对得上；原生不按协议来时明确失败 */
@OptIn(ExperimentalCoroutinesApi::class)
class ProtocolTest {
    /** 每次回调都原样转给共享层，不像 [FakeNativeChannel] 那样在终态后拦住 */
    private class RawChannel : NativeChannel {
        var emit: (String) -> Boolean = { false }
        var released = 0
        override fun callSync(module: String, method: String, params: String) = ""
        override fun post(module: String, method: String, params: String) = Unit
        override fun call(module: String, method: String, params: String, onEvent: (String) -> Boolean): () -> Unit {
            emit = onEvent
            return { released++ }
        }
    }

    @Test
    fun keyValueSamples() {
        val channel = KvSamples.channel()
        val kv = NativeKeyValueStore("settings", channel)
        assertEquals(3, kv.getInt("launchCount", 0))
        kv.putInt("launchCount", 4)
        assertTrue(kv.contains("launchCount") && kv.keys() == setOf("launchCount"))
        fun sent(method: String) = parseNativeObject(channel.callsOf(KvProtocol.MODULE, method).last().params)
        assertEquals(parseNativeObject(KvSamples.GET_PARAMS), sent("get"))
        assertEquals(parseNativeObject(KvSamples.PUT_PARAMS), sent("put"))
        assertEquals(parseNativeObject(KvSamples.CONTAINS_PARAMS), sent("contains"))
        assertEquals(parseNativeObject(KvSamples.KEYS_PARAMS), sent("keys"))
    }

    private suspend fun locate(reply: String) = NativeLocationProvider(FakeNativeChannel().onAsync("KRLocationModule.current") { _, emit -> emit(reply) }).current(LocationOptions())

    @Test
    fun locationSample() = runTest {
        val channel = LocationSamples.channel()
        val l = NativeLocationProvider(channel).current(LocationOptions())
        assertEquals(listOf(31.2304, 121.4737, 20.5, 1.5), listOf(l.latitude, l.longitude, l.accuracy, l.speed))
        assertEquals(1_798_340_400_000, l.timeMillis)
        assertEquals(parseNativeObject(LocationSamples.CURRENT_PARAMS), parseNativeObject(channel.calls.single().params))
    }

    /** 旧版本的原生没有可选字段，仍然能用 */
    @Test
    fun optionalFieldsHaveDefaults() = runTest {
        val l = locate("""{"ok":true,"latitude":31,"longitude":121}""")
        assertEquals(listOf(-1.0, 0.0), listOf(l.accuracy, l.speed))
    }

    /** 以前会得到坐标 (0, 0)，用户以为自己在几内亚湾 */
    @Test
    fun missingOrMistypedFieldsFail() = runTest {
        listOf("""{"ok":true,"longitude":121}""", """{"ok":true,"latitude":"31","longitude":121}""", """{"ok":true,"latitude":null,"longitude":121}""").forEach {
            assertEquals(PROTOCOL_ERROR, assertFailsWith<LocationException>(it) { locate(it) }.code)
        }
        assertEquals("denied", assertFailsWith<LocationException> { locate("""{"ok":false,"code":"denied"}""") }.code)
        assertFailsWith<LocationException> { locate("not json") }
    }

    /** 每个已迁移的模块按样例走一遍 */
    @Test
    fun otherSamples() = runTest {
        val permission = PermissionSamples.channel()
        assertEquals(PermissionStatus.GRANTED, NativePermissionService(permission).request(Permission.CAMERA))
        assertEquals(parseNativeObject(PermissionSamples.REQUEST_PARAMS), parseNativeObject(permission.calls.single().params))
        assertEquals(PermissionStatus.DENIED, NativePermissionService(FakeNativeChannel().onAsync("KRPermissionModule.status") { _, emit -> emit("{}") }).status(Permission.CAMERA))
        assertEquals(BiometricType.FACE, NativeBiometricService(BiometricSamples.channel()).availability().type)
        assertEquals("ok", NativeBiometricService(BiometricSamples.channel()).authenticate("验证身份").code)
        assertEquals("https://example.com", NativeCodeScanner(ScanSamples.channel()).scan())
        assertEquals("cHVi", NativeDeviceKeyService(DeviceKeySamples.channel()).create("login").getOrNull())
    }

    /** 参数和样例一致；原生返回的数组能读出来 */
    @Test
    fun arraysAndObjects() = runTest {
        fun sent(channel: FakeNativeChannel, sample: String) = assertEquals(parseNativeObject(sample), parseNativeObject(channel.calls.last().params))
        val storage = StorageSamples.channel()
        assertEquals(listOf(3L), NativeStorageService(storage).usage(listOf("/data/a")).getOrNull()?.dirs)
        sent(storage, StorageSamples.USAGE_PARAMS)
        NativeStorageService(storage).clean(listOf("/data/a"), 0, image = true, web = true)
        sent(storage, StorageSamples.CLEAN_PARAMS)
        val tracker = FakeNativeChannel()
        NativeTrackerProvider(tracker).track(TrackEvent("open_post", TrackType.CLICK, mapOf("id" to "p1"), 1_798_340_400_000))
        sent(tracker, TrackerSamples.TRACK_PARAMS)
        val broken = FakeNativeChannel().onAsync("KRStorageModule.usage") { _, emit -> emit("""{"ok":true,"image":1,"web":2,"dirs":3,"app":5,"free":6,"total":7}""") }
        assertEquals(PROTOCOL_ERROR, assertIs<AppError.Platform>(NativeStorageService(broken).usage(emptyList()).errorOrNull()).code)
    }

    @Test
    fun filesSecureStoreAndMedia() = runTest {
        val files = NativeFileSystem(FileSamples.channel())
        assertEquals(listOf("/data/cache", "hello", "5", "[a.txt]"), listOf(files.cacheDir, files.readText("/data/a.txt"), files.size("/data/a.txt").toString(), files.list("/data/a.txt").toString()))
        assertTrue(files.writeText("/data/a.txt", "hello", append = true) && files.move("/data/a.txt", "/data/b.txt"))
        assertEquals("abc", NativeSecureStore(SecureSamples.channel()).get("token"))
        assertEquals("t1", NativeNotificationService(PushSamples.channel()).registerPush().token)
        assertEquals(-12.5f, NativeAudioEngine(AudioSamples.channel()).recordStatus().getOrNull()?.db)
        val share = ShareSamples.channel()
        NativeShareService(share).share(ShareChannel.WECHAT, ShareContent.Link("https://example.com", "标题", "说明", "https://example.com/a.jpg"))
        assertEquals(parseNativeObject(ShareSamples.SHARE_PARAMS), parseNativeObject(share.calls.last().params))
    }

    @Test
    fun repeatedAndLateCallbacksAreIgnored() = runTest {
        val channel = RawChannel()
        val first = async { NativeLocationProvider(channel).current(LocationOptions()) }
        runCurrent()
        assertTrue(channel.emit(LocationSamples.CURRENT), "第一次就是终态，通道可以释放回调")
        assertTrue(channel.emit("""{"ok":false,"code":"timeout"}"""))
        assertEquals(31.2304, first.await().latitude)

        val cancelled = launch { NativeLocationProvider(channel).current(LocationOptions()) }
        runCurrent()
        cancelled.cancelAndJoin()
        assertEquals(1, channel.released, "取消后释放回调")
        channel.emit(LocationSamples.CURRENT)
    }

    @Test
    fun noCallbackTimesOut() = runTest {
        val channel = RawChannel()
        assertEquals("timeout", assertFailsWith<LocationException> { NativeLocationProvider(channel).current(LocationOptions(timeoutMs = 5_000)) }.code)
        assertEquals(8_000, currentTime)
        assertEquals(1, channel.released)
    }
}
