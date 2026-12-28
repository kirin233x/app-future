package com.carai.app.core.bridge

import com.carai.app.core.bridge.protocol.BiometricProtocol
import com.carai.app.core.bridge.protocol.KvProtocol
import com.carai.app.core.bridge.protocol.LocationProtocol
import com.carai.app.core.bridge.protocol.NativeException
import com.carai.app.core.bridge.protocol.PermissionProtocol
import com.carai.app.core.bridge.protocol.ScanProtocol
import com.carai.app.core.widget.HomeWidgetService
import com.carai.app.core.biometric.DeviceKeyService
import com.carai.app.core.share.ShareService
import com.carai.app.core.audio.AudioEngine
import com.carai.app.core.storage.StorageService
import com.carai.app.core.biometric.BiometricAvailability
import com.carai.app.core.biometric.BiometricOutcome
import com.carai.app.core.biometric.BiometricService
import com.carai.app.core.biometric.BiometricType
import com.carai.app.core.bridge.protocol.CryptoProtocol
import com.carai.app.core.bridge.protocol.DatabaseProtocol
import com.carai.app.core.bridge.protocol.FileProtocol
import com.carai.app.core.bridge.protocol.HttpProtocol
import com.carai.app.core.bridge.protocol.MediaProtocol
import com.carai.app.core.bridge.protocol.PushProtocol
import com.carai.app.core.bridge.protocol.SecureProtocol
import com.carai.app.core.bridge.protocol.SocketProtocol
import com.carai.app.core.bridge.protocol.SystemProtocol
import com.carai.app.core.bridge.protocol.TrackerProtocol
import com.carai.app.core.bridge.protocol.stringField
import com.carai.app.core.db.DatabaseException
import com.carai.app.core.db.Sql
import com.carai.app.core.db.SqlEngine
import com.carai.app.core.net.socket.SocketConnection
import com.carai.app.core.net.socket.SocketEngine
import com.carai.app.core.net.socket.SocketEvent
import com.carai.app.core.net.socket.SocketRequest
import com.carai.app.core.notify.LocalNotification
import com.carai.app.core.notify.NotificationService
import com.carai.app.core.notify.NotifyException
import com.carai.app.core.notify.PushToken
import com.carai.app.core.scan.CodeScanner
import com.carai.app.core.scan.ScanException
import com.carai.app.core.secure.SecureStore
import com.carai.app.core.util.Ids
import com.carai.app.core.media.MediaException
import com.carai.app.core.media.MediaPicker
import com.carai.app.core.media.PickOptions
import com.carai.app.core.media.PickedImage
import com.carai.app.core.media.PickedVideo
import com.carai.app.core.media.VideoPickOptions
import com.carai.app.core.crash.CrashRecord
import com.carai.app.core.crash.CrashSink
import com.carai.app.core.crypto.AesMode
import com.carai.app.core.crypto.CipherService
import com.carai.app.core.crypto.CryptoException
import com.carai.app.core.crypto.Pem
import com.carai.app.core.json.AppJson
import com.carai.app.core.location.CoordType
import com.carai.app.core.location.Location
import com.carai.app.core.location.LocationException
import com.carai.app.core.location.LocationOptions
import com.carai.app.core.location.LocationProvider
import com.carai.app.core.log.LogLevel
import com.carai.app.core.log.LogSink
import com.carai.app.core.media.MediaLibrary
import com.carai.app.core.net.HttpEngine
import com.carai.app.core.net.HttpRequest
import com.carai.app.core.net.HttpResponse
import com.carai.app.core.net.NetworkException
import com.carai.app.core.net.TransferProgress
import com.carai.app.core.perf.BridgeStats
import com.carai.app.core.permission.Permission
import com.carai.app.core.permission.PermissionService
import com.carai.app.core.permission.PermissionStatus
import com.carai.app.core.platform.DeviceInfo
import com.carai.app.core.platform.PlatformServices
import com.carai.app.core.platform.PlatformType
import com.carai.app.core.platform.SystemService
import com.carai.app.core.router.NavCommand
import com.carai.app.core.router.Navigator
import com.carai.app.core.router.RouteEntry
import com.carai.app.core.router.RouteTransition
import com.carai.app.core.storage.FileSystem
import com.carai.app.core.storage.KeyValueStore
import com.carai.app.core.storage.KeyValueStoreFactory
import com.carai.app.core.time.AppClock
import com.carai.app.core.time.SystemClock
import com.carai.app.core.tracker.TrackEvent
import com.carai.app.core.tracker.TrackerProvider
import com.carai.app.core.util.Codec
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/*
 * 平台能力的原生实现：全部建立在 [NativeChannel] 之上，与走 Kuikly 通道还是宿主通道无关。
 * 每个类对应一个三端原生 Module，协议见 docs/modules/bridge.md（改协议时三端 + 这里 + 文档一起改）。
 */

/** 生产环境的平台能力集合。想替换某项实现（例如埋点直接走 HTTP）时，构造时传入自定义实现即可 */
class ChannelPlatformServices(
    channel: NativeChannel,
    override val deviceInfo: DeviceInfo,
    override val logSink: LogSink? = ChannelLogSink(channel),
    override val navigator: Navigator = ChannelNavigator(channel),
    override val httpEngine: HttpEngine = NativeHttpEngine(channel),
    override val kvFactory: KeyValueStoreFactory = NativeKeyValueStoreFactory(channel),
    override val fileSystem: FileSystem = NativeFileSystem(channel),
    override val clock: AppClock = SystemClock,
    override val trackerProvider: TrackerProvider? = NativeTrackerProvider(channel),
    override val permissionService: PermissionService = NativePermissionService(channel),
    override val locationProvider: LocationProvider = NativeLocationProvider(channel),
    override val cipherService: CipherService = NativeCipherService(channel),
    override val systemService: SystemService = NativeSystemService(channel),
    override val mediaPicker: MediaPicker = NativeMediaPicker(channel),
    override val mediaLibrary: MediaLibrary? = if (deviceInfo.platform == PlatformType.OHOS) null else NativeMediaLibrary(channel),
    override val biometricService: BiometricService = NativeBiometricService(channel),
    override val secureStore: SecureStore = NativeSecureStore(channel),
    override val notificationService: NotificationService = NativeNotificationService(channel),
    override val codeScanner: CodeScanner = NativeCodeScanner(channel),
    override val socketEngine: SocketEngine = NativeSocketEngine(channel),
    override val sqlEngine: SqlEngine = NativeSqlEngine(channel),
    override val storageService: StorageService = NativeStorageService(channel),
    override val audioEngine: AudioEngine = NativeAudioEngine(channel),
    override val shareService: ShareService = NativeShareService(channel),
    override val deviceKeyService: DeviceKeyService = NativeDeviceKeyService(channel),
    override val homeWidgetService: HomeWidgetService = NativeHomeWidgetService(channel),
    override val crashSink: CrashSink? = NativeCrashSink(channel),
    override val bridgeStats: BridgeStats = BridgeStats(),
) : PlatformServices

// ---------------------------------------------------------------- KV（KRKVModule，同步）

class NativeKeyValueStore(override val id: String, private val channel: NativeChannel) : KeyValueStore {
    private fun get(key: String, type: String, default: String) = KvProtocol.get(channel, id, key, type, default)
    private fun put(key: String, type: String, value: String) {
        KvProtocol.put(channel, id, key, type, value)
    }

    override fun getString(key: String): String? = if (contains(key)) get(key, "string", "") else null
    override fun putString(key: String, value: String) = put(key, "string", value)
    override fun getInt(key: String, default: Int) = get(key, "int", default.toString()).toIntOrNull() ?: default
    override fun putInt(key: String, value: Int) = put(key, "int", value.toString())
    override fun getLong(key: String, default: Long) = get(key, "long", default.toString()).toLongOrNull() ?: default
    override fun putLong(key: String, value: Long) = put(key, "long", value.toString())
    override fun getBoolean(key: String, default: Boolean) = when (get(key, "bool", if (default) "1" else "0")) {
        "1", "true" -> true
        "0", "false" -> false
        else -> default
    }
    override fun putBoolean(key: String, value: Boolean) = put(key, "bool", if (value) "1" else "0")
    override fun getDouble(key: String, default: Double) = get(key, "double", default.toString()).toDoubleOrNull() ?: default
    override fun putDouble(key: String, value: Double) = put(key, "double", value.toString())
    override fun contains(key: String) = KvProtocol.contains(channel, id, key) == "1"
    override fun remove(key: String) {
        KvProtocol.remove(channel, id, key)
    }
    override fun keys(): Set<String> = runCatching { AppJson.parseToJsonElement(KvProtocol.keys(channel, id)).contentList().toSet() }.getOrDefault(emptySet())
    override fun clear() {
        KvProtocol.clear(channel, id)
    }
}

class NativeKeyValueStoreFactory(private val channel: NativeChannel) : KeyValueStoreFactory {
    override fun open(id: String): KeyValueStore = NativeKeyValueStore(id, channel)
}

// ---------------------------------------------------------------- 网络（KRHttpModule，异步多次回调）

/** core [HttpEngine] 的原生实现：GET/POST/PUT/DELETE/PATCH/HEAD + 上传 + 下载 + 进度 + 取消 */
class NativeHttpEngine(private val channel: NativeChannel) : HttpEngine {
    override suspend fun execute(request: HttpRequest): HttpResponse {
        // 兜底：原生异常未回调时避免协程永远挂起
        val timeoutMs = (request.timeoutSeconds + 10) * 1000L
        return withTimeoutOrNull(timeoutMs) { send(request) }
            ?: throw NetworkException("请求超时（${request.timeoutSeconds}s）")
    }

    private suspend fun send(request: HttpRequest): HttpResponse = suspendCancellableCoroutine { cont ->
        // 流式：鸿蒙要到结束才知道状态码，留下开头一段，非 2xx 时当作响应体
        var head = ByteArray(0)
        val release = HttpProtocol.request(
            channel,
            id = request.id,
            method = request.method.name,
            url = request.url,
            headers = request.headers,
            timeout = request.timeoutSeconds.toLong(),
            bodyBase64 = request.body?.let { Codec.base64Encode(it) },
            multipart = request.multipart?.map { HttpProtocol.RequestPart(it.name, it.value, it.filePath, it.fileName, it.contentType) },
            downloadTo = request.downloadTo,
            progress = request.onProgress != null,
            tls = request.tls?.let { HttpProtocol.RequestTls(it.certificates, it.pins, it.skipVerify) },
            appendFrom = request.sink?.appendFrom,
            stream = request.sink?.onChunk != null,
        ) { e ->
            if (!cont.isActive) return@request
            when (e) {
                is HttpProtocol.RequestEvent.Progress -> request.onProgress?.invoke(TransferProgress(e.bytes, e.total))
                is HttpProtocol.RequestEvent.Headers -> request.sink?.onHeaders?.invoke(e.headers.stringMap())
                is HttpProtocol.RequestEvent.Chunk -> {
                    val bytes = Codec.base64Decode(e.bodyBase64)
                    if (head.size < STREAM_HEAD_BYTES) head += bytes
                    request.sink?.onChunk?.invoke(bytes)
                }
                is HttpProtocol.RequestEvent.Complete -> {
                    val body = if (e.bodyBase64.isNotEmpty()) Codec.base64Decode(e.bodyBase64) else if (e.status in 200..299) ByteArray(0) else head
                    cont.resume(HttpResponse(e.status, e.headers.stringMap(), body, e.savedPath?.ifBlank { null }))
                }
                is HttpProtocol.RequestEvent.Error -> cont.resumeWithException(networkException(e))
                is HttpProtocol.RequestEvent.Broken -> cont.resumeWithException(NetworkException("网络模块返回的内容不对：${e.reason}"))
            }
        }
        cont.invokeOnCancellation {
            release()
            runCatching { HttpProtocol.cancel(channel, request.id) }
        }
    }

    private companion object { const val STREAM_HEAD_BYTES = 4_096 }
}

private fun networkException(e: HttpProtocol.RequestEvent.Error): NetworkException {
    val message = e.message.ifBlank { "网络请求失败" }
    return if (e.code == HttpProtocol.RequestErrors.TLS) NetworkException("证书校验失败：$message", retryable = false) else NetworkException(message)
}

// ---------------------------------------------------------------- 文件（KRFilesModule，同步）

class NativeFileSystem(private val channel: NativeChannel) : FileSystem {
    override val cacheDir: String by lazy { FileProtocol.cacheDir(channel) }
    override val filesDir: String by lazy { FileProtocol.filesDir(channel) }
    override fun exists(path: String) = FileProtocol.exists(channel, path) == "1"
    override fun readText(path: String): String? = if (exists(path)) FileProtocol.readText(channel, path) else null
    override fun writeText(path: String, text: String, append: Boolean) = FileProtocol.writeText(channel, path, text, append) == "1"
    override fun delete(path: String) = FileProtocol.delete(channel, path) == "1"
    override fun move(from: String, to: String) = FileProtocol.move(channel, from, to) == "1"
    override fun size(path: String) = FileProtocol.size(channel, path).toLongOrNull() ?: -1L
    override fun list(dir: String): List<String> =
        runCatching { AppJson.parseToJsonElement(FileProtocol.list(channel, dir)).contentList() }.getOrDefault(emptyList())
    override fun mkdirs(path: String) = FileProtocol.mkdirs(channel, path) == "1"
}

// ---------------------------------------------------------------- 埋点（KRTrackerModule，只发不收）

class NativeTrackerProvider(private val channel: NativeChannel) : TrackerProvider {
    override val name = "native"

    /** 埋点失败不影响业务 */
    private fun post(send: () -> Unit) {
        runCatching(send)
    }

    override fun track(event: TrackEvent) = post { TrackerProtocol.track(channel, event.name, event.type.name.lowercase(), event.params, event.timeMillis) }
    override fun setUserId(userId: String?) = post { TrackerProtocol.setUserId(channel, userId.orEmpty()) }
    override fun setCommonParams(params: Map<String, Any?>) = post { TrackerProtocol.setCommonParams(channel, params) }
    override fun flush() = post { TrackerProtocol.flush(channel) }
}

/** 崩溃 SDK 出口：与埋点共用 KRTrackerModule（都是「转给第三方 SDK、只发不收」），宿主实现 CrashAdapter */
class NativeCrashSink(private val channel: NativeChannel) : CrashSink {
    override fun report(record: CrashRecord) = with(record) { TrackerProtocol.crash(channel, kind.name.lowercase(), type, message, stack, context, timeMillis) }
    override fun setUserId(hashedUserId: String?) = TrackerProtocol.setCrashUserId(channel, hashedUserId.orEmpty())
}

// ---------------------------------------------------------------- 权限（KRPermissionModule，异步）

class NativePermissionService(private val channel: NativeChannel) : PermissionService {
    override suspend fun status(permission: Permission) = of { PermissionProtocol.status(channel, permission.id).status }
    override suspend fun request(permission: Permission) = of { PermissionProtocol.request(channel, permission.id).status }
    override fun openAppSettings() = PermissionProtocol.openSettings(channel)

    /** 问不出结果时当作没有权限 */
    private suspend fun of(query: suspend () -> String): PermissionStatus =
        try { PermissionStatus.of(query()) } catch (e: NativeException) { PermissionStatus.DENIED }
}

// ---------------------------------------------------------------- 定位（KRLocationModule，异步）

class NativeLocationProvider(private val channel: NativeChannel) : LocationProvider {
    override suspend fun current(options: LocationOptions): Location {
        val r = try {
            withTimeoutOrNull(options.timeoutMs + 3000) { LocationProtocol.current(channel, options.accuracy.id, options.timeoutMs, options.maxCacheAgeMs) }
        } catch (e: NativeException) {
            throw LocationException(e.code, e.message.orEmpty())
        } ?: throw LocationException(LocationProtocol.CurrentErrors.TIMEOUT, "定位超时")
        return Location(r.latitude, r.longitude, r.accuracy, r.altitude, r.speed, r.time, CoordType.WGS84)
    }
}

// ---------------------------------------------------------------- 加解密（KRCryptoModule，同步）

class NativeCipherService(private val channel: NativeChannel) : CipherService {
    private fun bytes(raw: String): ByteArray {
        val r = NativeResult(parseNativeObject(raw))
        if (!r.ok) throw CryptoException(r.str("message").ifBlank { "加解密失败" })
        // 缺了 data 不能当成空内容，否则会拿空密文、空随机数接着用
        return Codec.base64Decode(try { r.stringField("data") } catch (e: NativeException) { throw CryptoException(e.message.orEmpty()) })
    }

    private fun b64(b: ByteArray) = Codec.base64Encode(b)

    override fun aesEncrypt(mode: AesMode, key: ByteArray, iv: ByteArray, plain: ByteArray) =
        bytes(CryptoProtocol.aesEncrypt(channel, mode.id, b64(key), b64(iv), b64(plain)))
    override fun aesDecrypt(mode: AesMode, key: ByteArray, iv: ByteArray, cipher: ByteArray) =
        bytes(CryptoProtocol.aesDecrypt(channel, mode.id, b64(key), b64(iv), b64(cipher)))
    override fun rsaEncrypt(publicKey: ByteArray, plain: ByteArray) =
        bytes(CryptoProtocol.rsaEncrypt(channel, b64(publicKey), b64(Pem.spkiToPkcs1(publicKey)), b64(plain)))
    override fun randomBytes(size: Int) = bytes(CryptoProtocol.randomBytes(channel, size))
}

// ---------------------------------------------------------------- 媒体（KRMediaModule，异步单次）

class NativeMediaPicker(private val channel: NativeChannel) : MediaPicker {
    override suspend fun pickImages(options: PickOptions): List<PickedImage> = unlessCancelled(emptyList()) {
        MediaProtocol.pickImages(channel, options.source.id, options.maxCount, options.maxSide, options.quality).images
            .filter { it.path.isNotBlank() }
            .map { PickedImage(it.path, it.width, it.height, it.size, it.mimeType) }
    }

    override suspend fun pickVideos(options: VideoPickOptions): List<PickedVideo> = unlessCancelled(emptyList()) {
        MediaProtocol.pickVideos(channel, options.source.id, options.maxCount, options.maxBytes, options.maxSeconds).videos
            .filter { it.path.isNotBlank() }
            .map { PickedVideo(it.path, it.cover, it.width, it.height, it.durationMs, it.size, it.mimeType) }
    }

    override suspend fun saveToAlbum(path: String): Boolean = unlessCancelled(false) {
        MediaProtocol.saveToAlbum(channel, path)
        true
    }

    /** 用户取消不算出错 */
    private suspend fun <T> unlessCancelled(cancelled: T, action: suspend () -> T): T = try {
        action()
    } catch (e: NativeException) {
        if (e.code == MediaProtocol.PickImagesErrors.CANCELLED) cancelled else throw MediaException(e.code, e.message.orEmpty())
    }
}

// ---------------------------------------------------------------- 生物识别（KRBiometricModule，异步单次）

/**
 * availability {} → {ok:true, available, type: fingerprint|face|other|none, reason?}
 * authenticate {reason} → {ok:true} / {ok:false, code: cancelled|failed|locked|not_available|error, message}
 */
class NativeBiometricService(private val channel: NativeChannel) : BiometricService {
    override suspend fun availability(): BiometricAvailability {
        val r = try { BiometricProtocol.availability(channel) } catch (e: NativeException) { return BiometricAvailability(false, BiometricType.NONE, e.code) }
        return BiometricAvailability(r.available, BiometricType.of(r.type), r.reason.ifBlank { null })
    }

    override suspend fun authenticate(reason: String): BiometricOutcome {
        try { BiometricProtocol.authenticate(channel, reason) } catch (e: NativeException) { return BiometricOutcome(e.code, e.message.orEmpty()) }
        return BiometricOutcome("ok")
    }
}

/**
 * 路由落地：KRSystemModule.navigate → 宿主的页面栈（`native/` 前缀开原生页，其余开 Kuikly 容器）。
 * 宿主执行后经 NativeApi `router.sync` 回报栈。
 */
class ChannelNavigator(private val channel: NativeChannel) : Navigator {
    override fun navigate(command: NavCommand) = when (command) {
        is NavCommand.Push -> open("push", command.seq, command.entry, command.transition)
        is NavCommand.Replace -> open("replace", command.seq, command.entry, command.transition)
        is NavCommand.Back -> SystemProtocol.navigate(channel, "back", command.seq, delta = command.delta, from = command.from)
        is NavCommand.BackTo -> SystemProtocol.navigate(channel, "backTo", command.seq, target = command.target)
        is NavCommand.Main -> SystemProtocol.navigate(channel, "main", command.seq, id = command.entry.id, page = command.entry.page)
    }

    private fun open(op: String, seq: Int, e: RouteEntry, transition: RouteTransition) = SystemProtocol.navigate(
        channel, op, seq, e.id, e.page, params = e.params.filterValues { it != null }, transition = transition.id,
    )
}

/** 日志 → KRSystemModule.log → Logcat / NSLog / hilog */
class ChannelLogSink(private val channel: NativeChannel) : LogSink {
    override fun log(level: LogLevel, tag: String, message: String, throwable: Throwable?) {
        val msg = if (throwable != null) "$message\n${throwable.stackTraceToString()}" else message
        runCatching { SystemProtocol.log(channel, level.name.lowercase(), tag, msg) }
    }
}

// ---------------------------------------------------------------- 安全存储（KRSecureModule，同步）

class NativeSecureStore(private val channel: NativeChannel) : SecureStore {
    private fun result(raw: String) = NativeResult(parseNativeObject(raw))

    override fun get(key: String): String? = result(SecureProtocol.get(channel, key)).takeIf { it.ok }?.str("value")
    override fun put(key: String, value: String): Boolean = result(SecureProtocol.put(channel, key, value)).ok
    override fun remove(key: String) { SecureProtocol.remove(channel, key) }
    override fun clear() { SecureProtocol.clear(channel) }
}

// ---------------------------------------------------------------- 通知与推送（KRPushModule）

class NativeNotificationService(private val channel: NativeChannel) : NotificationService {
    private fun post(send: () -> Unit) {
        runCatching(send)
    }

    override suspend fun registerPush(): PushToken {
        val r = try {
            withTimeoutOrNull(20_000) { PushProtocol.register(channel) }
        } catch (e: NativeException) {
            throw NotifyException(e.code, e.message.orEmpty())
        } ?: throw NotifyException("timeout", "获取推送令牌超时")
        return PushToken(r.provider, r.token)
    }

    override fun show(notification: LocalNotification) = with(notification) {
        post { PushProtocol.show(this@NativeNotificationService.channel, id, title, body, channel.id, link, progress?.coerceIn(0, 100)) }
    }
    override fun cancel(id: String) = post { PushProtocol.cancel(channel, id) }
    override fun cancelAll() = post { PushProtocol.cancelAll(channel) }
    override fun setBadge(count: Int) = post { PushProtocol.setBadge(channel, count) }
}

// ---------------------------------------------------------------- 扫码（KRScanModule，异步单次）

/** scan {} → {ok:true, text} / {ok:false, code: cancelled|unavailable|error, message} */
class NativeCodeScanner(private val channel: NativeChannel) : CodeScanner {
    override suspend fun scan(): String? = try {
        ScanProtocol.scan(channel).text
    } catch (e: NativeException) {
        if (e.code == ScanProtocol.ScanErrors.CANCELLED) null else throw ScanException(e.code, e.message.orEmpty())
    }
}

// ---------------------------------------------------------------- 长连接（KRSocketModule，异步多次）

class NativeSocketEngine(private val channel: NativeChannel) : SocketEngine {
    override fun open(request: SocketRequest, onEvent: (SocketEvent) -> Unit): SocketConnection {
        val id = Ids.short()
        val release = SocketProtocol.open(channel, id, request.url, request.headers) { e ->
            onEvent(
                when (e) {
                    is SocketProtocol.OpenEvent.Opened -> SocketEvent.Open
                    is SocketProtocol.OpenEvent.Text -> SocketEvent.Text(e.text)
                    is SocketProtocol.OpenEvent.Closed -> SocketEvent.Closed(e.code, e.reason)
                    is SocketProtocol.OpenEvent.Failed -> SocketEvent.Failed(e.message.ifBlank { "socket error" })
                    is SocketProtocol.OpenEvent.Broken -> SocketEvent.Failed(e.reason)
                },
            )
        }
        return object : SocketConnection {
            override fun send(text: String) = SocketProtocol.send(channel, id, text)
            override fun close() {
                release()
                runCatching { SocketProtocol.close(channel, id) }
            }
        }
    }
}

// ---------------------------------------------------------------- 数据库（KRDatabaseModule，异步单次）

class NativeSqlEngine(private val channel: NativeChannel) : SqlEngine {
    override suspend fun query(db: String, statement: Sql): List<JsonObject> = sql {
        DatabaseProtocol.query(channel, db, statement.sql, statement.args.map(::arg)).rows.mapNotNull { it as? JsonObject }
    }

    override suspend fun batch(db: String, statements: List<Sql>) = sql {
        DatabaseProtocol.batch(channel, db, statements.map { DatabaseProtocol.BatchStatement(it.sql, it.args.map(::arg)) })
    }

    private suspend fun <T> sql(action: suspend () -> T): T = try { action() } catch (e: NativeException) { throw DatabaseException(e.message.orEmpty()) }

    private fun arg(v: Any?): Any? = if (v is Boolean) (if (v) 1 else 0) else v
}
