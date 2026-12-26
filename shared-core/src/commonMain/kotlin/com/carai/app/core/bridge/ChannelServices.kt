package com.carai.app.core.bridge

import com.carai.app.core.storage.StorageService
import com.carai.app.core.bridge.NativeModuleNames as M
import com.carai.app.core.biometric.BiometricAvailability
import com.carai.app.core.biometric.BiometricOutcome
import com.carai.app.core.biometric.BiometricService
import com.carai.app.core.biometric.BiometricType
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
import com.carai.app.core.platform.ScreenOrientation
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.appCatching
import com.carai.app.core.scan.CodeScanner
import com.carai.app.core.scan.ScanException
import com.carai.app.core.secure.SecureStore
import com.carai.app.core.util.Ids
import com.carai.app.core.media.MediaException
import com.carai.app.core.media.MediaPicker
import com.carai.app.core.media.PickOptions
import com.carai.app.core.media.PickedImage
import com.carai.app.core.platform.AppShortcut
import com.carai.app.core.platform.HapticType
import com.carai.app.core.platform.NetworkType
import com.carai.app.core.platform.SystemState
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
import com.carai.app.core.net.HttpEngine
import com.carai.app.core.net.HttpRequest
import com.carai.app.core.net.HttpResponse
import com.carai.app.core.net.NetworkException
import com.carai.app.core.net.TransferProgress
import com.carai.app.core.permission.Permission
import com.carai.app.core.permission.PermissionService
import com.carai.app.core.permission.PermissionStatus
import com.carai.app.core.platform.DeviceInfo
import com.carai.app.core.platform.PlatformServices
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
import kotlinx.serialization.json.JsonArray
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
    override val biometricService: BiometricService = NativeBiometricService(channel),
    override val secureStore: SecureStore = NativeSecureStore(channel),
    override val notificationService: NotificationService = NativeNotificationService(channel),
    override val codeScanner: CodeScanner = NativeCodeScanner(channel),
    override val socketEngine: SocketEngine = NativeSocketEngine(channel),
    override val sqlEngine: SqlEngine = NativeSqlEngine(channel),
    override val storageService: StorageService = NativeStorageService(channel),
    override val crashSink: CrashSink? = NativeCrashSink(channel),
) : PlatformServices

// ---------------------------------------------------------------- KV（KRKVModule，同步）

class NativeKeyValueStore(override val id: String, private val channel: NativeChannel) : KeyValueStore {
    private fun call(method: String, vararg p: Pair<String, Any?>): String =
        channel.callSync(M.KV, method, nativeArgs("id" to id, *p))

    private fun get(key: String, type: String, default: String) = call("get", "key" to key, "type" to type, "default" to default)
    private fun put(key: String, type: String, value: String) {
        call("put", "key" to key, "type" to type, "value" to value)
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
    override fun contains(key: String) = call("contains", "key" to key) == "1"
    override fun remove(key: String) {
        call("remove", "key" to key)
    }
    override fun keys(): Set<String> = runCatching { AppJson.parseToJsonElement(call("keys")).contentList().toSet() }.getOrDefault(emptySet())
    override fun clear() {
        call("clear")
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
        val params = nativeArgs(
            "id" to request.id,
            "method" to request.method.name,
            "url" to request.url,
            "headers" to request.headers,
            "timeout" to request.timeoutSeconds,
            "bodyBase64" to request.body?.let { Codec.base64Encode(it) },
            "multipart" to request.multipart?.map { p ->
                listOf("name" to p.name, "value" to p.value, "filePath" to p.filePath, "fileName" to p.fileName, "contentType" to p.contentType)
                    .filter { it.second != null }.toMap()
            },
            "downloadTo" to request.downloadTo,
            "progress" to (request.onProgress != null),
            "tls" to request.tls?.let { mapOf("certificates" to it.certificates, "pins" to it.pins, "skipVerify" to it.skipVerify) },
            "appendFrom" to request.sink?.appendFrom,
            "stream" to (request.sink?.onChunk != null),
        )
        // 流式：鸿蒙要到结束才知道状态码，留下开头一段，非 2xx 时当作响应体
        var head = ByteArray(0)
        val release = channel.call(M.HTTP, "request", params) { raw ->
            val e = NativeResult(parseNativeObject(raw))
            when (e.str("event")) {
                "progress" -> {
                    request.onProgress?.invoke(TransferProgress(e.long("bytes"), e.long("total", -1)))
                    false
                }
                "headers" -> {
                    if (cont.isActive) request.sink?.onHeaders?.invoke((e["headers"] as? JsonObject)?.stringMap().orEmpty())
                    false
                }
                "chunk" -> {
                    val bytes = Codec.base64Decode(e.str("bodyBase64"))
                    if (head.size < STREAM_HEAD_BYTES) head += bytes
                    if (cont.isActive) request.sink?.onChunk?.invoke(bytes)
                    false
                }
                "complete" -> {
                    if (cont.isActive) {
                        val status = e.long("status").toInt()
                        val headers = (e["headers"] as? JsonObject)?.stringMap() ?: emptyMap()
                        val body = e.str("bodyBase64").let { if (it.isNotEmpty()) Codec.base64Decode(it) else if (status in 200..299) ByteArray(0) else head }
                        cont.resume(HttpResponse(status, headers, body, e.str("savedPath").ifBlank { null }))
                    }
                    true
                }
                else -> {
                    if (cont.isActive) cont.resumeWithException(e.toNetworkException())
                    true
                }
            }
        }
        cont.invokeOnCancellation {
            release()
            runCatching { channel.post(M.HTTP, "cancel", nativeArgs("id" to request.id)) }
        }
    }

    private companion object { const val STREAM_HEAD_BYTES = 4_096 }
}

private fun NativeResult.toNetworkException(): NetworkException {
    val message = str("message").ifBlank { "网络请求失败" }
    return if (str("code") == "tls") NetworkException("证书校验失败：$message", retryable = false) else NetworkException(message)
}

// ---------------------------------------------------------------- 文件（KRFileModule，同步）

class NativeFileSystem(private val channel: NativeChannel) : FileSystem {
    private fun call(method: String, vararg p: Pair<String, Any?>) = channel.callSync(M.FILE, method, nativeArgs(*p))

    override val cacheDir: String by lazy { call("cacheDir") }
    override val filesDir: String by lazy { call("filesDir") }
    override fun exists(path: String) = call("exists", "path" to path) == "1"
    override fun readText(path: String): String? = if (exists(path)) call("readText", "path" to path) else null
    override fun writeText(path: String, text: String, append: Boolean) =
        call("writeText", "path" to path, "text" to text, "append" to append) == "1"
    override fun delete(path: String) = call("delete", "path" to path) == "1"
    override fun move(from: String, to: String) = call("move", "path" to from, "to" to to) == "1"
    override fun size(path: String) = call("size", "path" to path).toLongOrNull() ?: -1L
    override fun list(dir: String): List<String> =
        runCatching { AppJson.parseToJsonElement(call("list", "path" to dir)).contentList() }.getOrDefault(emptyList())
    override fun mkdirs(path: String) = call("mkdirs", "path" to path) == "1"
}

// ---------------------------------------------------------------- 埋点（KRTrackerModule，只发不收）

class NativeTrackerProvider(private val channel: NativeChannel) : TrackerProvider {
    override val name = "native"
    private fun post(method: String, vararg p: Pair<String, Any?>) {
        runCatching { channel.post(M.TRACKER, method, nativeArgs(*p)) }
    }

    override fun track(event: TrackEvent) =
        post("track", "name" to event.name, "type" to event.type.name.lowercase(), "params" to event.params, "time" to event.timeMillis)
    override fun setUserId(userId: String?) = post("setUserId", "userId" to (userId ?: ""))
    override fun setCommonParams(params: Map<String, Any?>) = post("setCommonParams", "params" to params)
    override fun flush() = post("flush")
}

/** 崩溃 SDK 出口：与埋点共用 KRTrackerModule（都是「转给第三方 SDK、只发不收」），宿主实现 CrashAdapter */
class NativeCrashSink(private val channel: NativeChannel) : CrashSink {
    override fun report(record: CrashRecord) = channel.post(
        M.TRACKER, "crash",
        nativeArgs(
            "kind" to record.kind.name.lowercase(), "type" to record.type, "message" to record.message,
            "stack" to record.stack, "context" to record.context, "time" to record.timeMillis,
        ),
    )
    override fun setUserId(hashedUserId: String?) = channel.post(M.TRACKER, "setCrashUserId", nativeArgs("userId" to (hashedUserId ?: "")))
}

// ---------------------------------------------------------------- 权限（KRPermissionModule，异步）

class NativePermissionService(private val channel: NativeChannel) : PermissionService {
    override suspend fun status(permission: Permission) = query("status", permission)
    override suspend fun request(permission: Permission) = query("request", permission)
    override fun openAppSettings() = channel.post(M.PERMISSION, "openSettings")

    private suspend fun query(method: String, p: Permission): PermissionStatus {
        val r = channel.await(M.PERMISSION, method, nativeArgs("permission" to p.id))
        return if (r.ok) PermissionStatus.of(r.str("status")) else PermissionStatus.DENIED
    }
}

// ---------------------------------------------------------------- 定位（KRLocationModule，异步）

class NativeLocationProvider(private val channel: NativeChannel) : LocationProvider {
    override suspend fun current(options: LocationOptions): Location {
        val params = nativeArgs("accuracy" to options.accuracy.id, "timeoutMs" to options.timeoutMs, "maxCacheAgeMs" to options.maxCacheAgeMs)
        val r = withTimeoutOrNull(options.timeoutMs + 3000) { channel.await(M.LOCATION, "current", params) }
            ?: throw LocationException("timeout", "定位超时")
        if (!r.ok) throw LocationException(r.code, r.message)
        return Location(
            latitude = r.double("latitude"),
            longitude = r.double("longitude"),
            accuracy = r.double("accuracy", -1.0),
            altitude = r.double("altitude"),
            speed = r.double("speed"),
            timeMillis = r.long("time"),
            coordType = CoordType.WGS84,
        )
    }
}

// ---------------------------------------------------------------- 加解密（KRCryptoModule，同步）

class NativeCipherService(private val channel: NativeChannel) : CipherService {
    private fun call(method: String, vararg p: Pair<String, Any?>): ByteArray {
        val r = NativeResult(parseNativeObject(channel.callSync(M.CRYPTO, method, nativeArgs(*p))))
        if (!r.ok) throw CryptoException(r.str("message").ifBlank { "加解密失败" })
        return Codec.base64Decode(r.str("data"))
    }

    private fun b64(b: ByteArray) = Codec.base64Encode(b)

    override fun aesEncrypt(mode: AesMode, key: ByteArray, iv: ByteArray, plain: ByteArray) =
        call("aesEncrypt", "mode" to mode.id, "key" to b64(key), "iv" to b64(iv), "data" to b64(plain))
    override fun aesDecrypt(mode: AesMode, key: ByteArray, iv: ByteArray, cipher: ByteArray) =
        call("aesDecrypt", "mode" to mode.id, "key" to b64(key), "iv" to b64(iv), "data" to b64(cipher))
    override fun rsaEncrypt(publicKey: ByteArray, plain: ByteArray) =
        call("rsaEncrypt", "spki" to b64(publicKey), "pkcs1" to b64(Pem.spkiToPkcs1(publicKey)), "data" to b64(plain))
    override fun randomBytes(size: Int) = call("randomBytes", "size" to size)
}

// ---------------------------------------------------------------- 系统（KRSystemModule）

class NativeSystemService(private val channel: NativeChannel) : SystemService {
    private fun post(method: String, vararg p: Pair<String, Any?>) {
        runCatching { channel.post(M.SYSTEM, method, nativeArgs(*p)) }
    }
    override fun setStatusBarDarkContent(darkContent: Boolean) = post("setStatusBarStyle", "darkContent" to darkContent)
    override fun openAppSettings() = post("openAppSettings")
    override fun copyToClipboard(text: String) = post("copyToClipboard", "text" to text)
    override fun dial(phone: String) = post("dial", "phone" to phone)
    override fun share(text: String, url: String?, title: String?) = post("share", "text" to text, "url" to url, "title" to title)
    override fun vibrate(type: HapticType) = post("vibrate", "type" to type.id)
    override fun setKeepScreenOn(on: Boolean) = post("setKeepScreenOn", "on" to on)
    override fun setSecureScreen(on: Boolean) = post("setSecureScreen", "on" to on)
    /** {value: 0..1}；-1 = 恢复系统亮度 */
    override fun setBrightness(value: Float?) = post("setBrightness", "value" to (value?.coerceIn(0f, 1f) ?: -1f))
    override fun setOrientation(orientation: ScreenOrientation) = post("setOrientation", "orientation" to orientation.id)

    /** 异步单次：{url} → {ok:true, opened:bool} */
    override suspend fun openUrl(url: String): Boolean = ask("openUrl", "url" to url)?.flag("opened") ?: false
    /** 异步单次：{url} → {ok:true, can:bool} */
    override suspend fun canOpenUrl(url: String): Boolean = ask("canOpenUrl", "url" to url)?.flag("can") ?: false
    /** 异步单次：{} → {ok:true, type: wifi|cellular|ethernet|none|unknown} */
    override suspend fun networkType(): NetworkType = NetworkType.of(ask("networkType")?.str("type"))

    /** 异步多次：{} → {event:"progress", network, dark, language, fontScale, reduceMotion, foreground}，只带变化的字段；首次带全部。cancelObserve 取消 */
    override fun observe(onChange: (SystemState) -> Unit): () -> Unit {
        val release = runCatching {
            channel.call(M.SYSTEM, "observe", "{}") { raw ->
                val r = NativeResult(parseNativeObject(raw))
                onChange(
                    SystemState(
                        network = r.str("network").ifBlank { null }?.let(NetworkType::of),
                        dark = r.str("dark").ifBlank { null }?.let { it == "true" || it == "1" },
                        language = r.str("language").ifBlank { null },
                        fontScale = r.str("fontScale").toFloatOrNull(),
                        reduceMotion = r.str("reduceMotion").ifBlank { null }?.let { it == "true" || it == "1" },
                        foreground = r.str("foreground").ifBlank { null }?.let { it == "true" || it == "1" },
                    ),
                )
                false
            }
        }.getOrNull()
        return {
            release?.invoke()
            post("cancelObserve")
        }
    }

    /** 异步单次：{items:[{id,title,link}]} → {ok:true} / {ok:false, code: unsupported|failed, message} */
    override suspend fun setShortcuts(items: List<AppShortcut>): AppResult<Unit> = request("setShortcuts", "items" to items.map(::shortcutArgs))
    /** 异步单次：{} → {ok:true, can:bool} */
    override suspend fun canPinShortcut(): Boolean = ask("canPinShortcut")?.flag("can") ?: false
    /** 异步单次：{id, title, link} → {ok:true}（已弹出系统确认框）/ {ok:false, code: unsupported|failed, message} */
    override suspend fun pinShortcut(item: AppShortcut): AppResult<Unit> = request("pinShortcut", *shortcutArgs(item).toList().toTypedArray())

    private fun shortcutArgs(item: AppShortcut) = mapOf("id" to item.id, "title" to item.title, "link" to item.link)

    /** 和 [ask] 一样，但把失败原因交给调用方 */
    private suspend fun request(method: String, vararg p: Pair<String, Any?>): AppResult<Unit> {
        val r = appCatching { withTimeoutOrNull(5_000) { channel.await(M.SYSTEM, method, nativeArgs(*p)) } }
        val reply = when (r) {
            is AppResult.Failure -> return r
            is AppResult.Success -> r.value ?: return AppResult.Failure(AppError.Platform("timeout", "系统没有响应"))
        }
        return if (reply.ok) AppResult.Success(Unit) else AppResult.Failure(AppError.Platform(reply.code, reply.message.ifEmpty { "当前系统不支持" }))
    }

    private suspend fun ask(method: String, vararg p: Pair<String, Any?>): NativeResult? =
        runCatching { withTimeoutOrNull(5_000) { channel.await(M.SYSTEM, method, nativeArgs(*p)) } }.getOrNull()?.takeIf { it.ok }

    private fun NativeResult.flag(key: String) = str(key).let { it == "true" || it == "1" }
}

// ---------------------------------------------------------------- 媒体（KRMediaModule，异步单次）

/**
 * pickImages {source: album|camera, maxCount, maxSide, quality}
 * → {ok:true, images:[{path, width, height, size, mimeType}]} / {ok:false, code: cancelled|unavailable|io, message}
 */
class NativeMediaPicker(private val channel: NativeChannel) : MediaPicker {
    override suspend fun pickImages(options: PickOptions): List<PickedImage> {
        val r = channel.await(
            M.MEDIA, "pickImages",
            nativeArgs("source" to options.source.id, "maxCount" to options.maxCount, "maxSide" to options.maxSide, "quality" to options.quality),
        )
        if (!r.ok) {
            if (r.code == "cancelled") return emptyList()
            throw MediaException(r.code, r.message)
        }
        val list = r["images"] as? JsonArray ?: return emptyList()
        return list.mapNotNull { e ->
            val o = NativeResult(e as? JsonObject ?: return@mapNotNull null)
            val path = o.str("path").ifBlank { return@mapNotNull null }
            PickedImage(path, o.long("width").toInt(), o.long("height").toInt(), o.long("size"), o.str("mimeType").ifBlank { "image/jpeg" })
        }
    }

    /** saveToAlbum {path} → {ok:true} / {ok:false, code: cancelled|denied|io, message} */
    override suspend fun saveToAlbum(path: String): Boolean {
        val r = channel.await(M.MEDIA, "saveToAlbum", nativeArgs("path" to path))
        if (!r.ok && r.code != "cancelled") throw MediaException(r.code, r.message)
        return r.ok
    }
}

// ---------------------------------------------------------------- 生物识别（KRBiometricModule，异步单次）

/**
 * availability {} → {ok:true, available, type: fingerprint|face|other|none, reason?}
 * authenticate {reason} → {ok:true} / {ok:false, code: cancelled|failed|locked|not_available|error, message}
 */
class NativeBiometricService(private val channel: NativeChannel) : BiometricService {
    override suspend fun availability(): BiometricAvailability {
        val r = channel.await(M.BIOMETRIC, "availability")
        val available = r.str("available").let { it == "true" || it == "1" }
        return BiometricAvailability(available, BiometricType.of(r.str("type")), r.str("reason").ifBlank { null })
    }

    override suspend fun authenticate(reason: String): BiometricOutcome {
        val r = channel.await(M.BIOMETRIC, "authenticate", nativeArgs("reason" to reason))
        return if (r.ok) BiometricOutcome("ok") else BiometricOutcome(r.code, r.message)
    }
}

/**
 * 路由落地：KRSystemModule.navigate → 宿主的页面栈（`native/` 前缀开原生页，其余开 Kuikly 容器）。
 * 宿主执行后经 NativeApi `router.sync` 回报栈。
 */
class ChannelNavigator(private val channel: NativeChannel) : Navigator {
    override fun navigate(command: NavCommand) = channel.post(M.SYSTEM, "navigate", args(command))

    private fun args(c: NavCommand): String = when (c) {
        is NavCommand.Push -> open("push", c.seq, c.entry, c.transition)
        is NavCommand.Replace -> open("replace", c.seq, c.entry, c.transition)
        is NavCommand.Back -> nativeArgs("op" to "back", "seq" to c.seq, "delta" to c.delta, "from" to c.from)
        is NavCommand.BackTo -> nativeArgs("op" to "backTo", "seq" to c.seq, "target" to c.target)
        is NavCommand.Main -> nativeArgs("op" to "main", "seq" to c.seq, "id" to c.entry.id, "page" to c.entry.page)
    }

    private fun open(op: String, seq: Int, e: RouteEntry, transition: RouteTransition) = nativeArgs(
        "op" to op, "seq" to seq, "id" to e.id, "page" to e.page,
        "params" to e.params.filterValues { it != null }, "transition" to transition.id,
    )
}

/** 日志 → KRSystemModule.log → Logcat / NSLog / hilog */
class ChannelLogSink(private val channel: NativeChannel) : LogSink {
    override fun log(level: LogLevel, tag: String, message: String, throwable: Throwable?) {
        val msg = if (throwable != null) "$message\n${throwable.stackTraceToString()}" else message
        runCatching { channel.post(M.SYSTEM, "log", nativeArgs("level" to level.name.lowercase(), "tag" to tag, "message" to msg)) }
    }
}

// ---------------------------------------------------------------- 安全存储（KRSecureModule，同步）

/**
 * get {key} → {ok:true, value} / {ok:false}；put {key, value} → {ok}；remove {key}；clear {}
 * 值按 UTF-8 文本存取。
 */
class NativeSecureStore(private val channel: NativeChannel) : SecureStore {
    private fun call(method: String, vararg p: Pair<String, Any?>) =
        NativeResult(parseNativeObject(channel.callSync(M.SECURE, method, nativeArgs(*p))))

    override fun get(key: String): String? = call("get", "key" to key).takeIf { it.ok }?.str("value")
    override fun put(key: String, value: String): Boolean = call("put", "key" to key, "value" to value).ok
    override fun remove(key: String) { call("remove", "key" to key) }
    override fun clear() { call("clear") }
}

// ---------------------------------------------------------------- 通知与推送（KRPushModule）

/**
 * register {} → 异步单次 {ok:true, provider, token} / {ok:false, code: not_configured|failed, message}
 * show {id, title, body, channel, link?}、cancel {id}、cancelAll {}、setBadge {count}：只发不收
 */
class NativeNotificationService(private val channel: NativeChannel) : NotificationService {
    private fun post(method: String, vararg p: Pair<String, Any?>) {
        runCatching { channel.post(M.PUSH, method, nativeArgs(*p)) }
    }

    override suspend fun registerPush(): PushToken {
        val r = withTimeoutOrNull(20_000) { channel.await(M.PUSH, "register") } ?: throw NotifyException("timeout", "获取推送令牌超时")
        if (!r.ok) throw NotifyException(r.code, r.message)
        return PushToken(r.str("provider"), r.str("token"))
    }

    override fun show(notification: LocalNotification) = with(notification) {
        post("show", "id" to id, "title" to title, "body" to body, "channel" to channel.id, "link" to link, "progress" to progress?.coerceIn(0, 100))
    }
    override fun cancel(id: String) = post("cancel", "id" to id)
    override fun cancelAll() = post("cancelAll")
    override fun setBadge(count: Int) = post("setBadge", "count" to count)
}

// ---------------------------------------------------------------- 扫码（KRScanModule，异步单次）

/** scan {} → {ok:true, text} / {ok:false, code: cancelled|unavailable|error, message} */
class NativeCodeScanner(private val channel: NativeChannel) : CodeScanner {
    override suspend fun scan(): String? {
        val r = channel.await(M.SCAN, "scan")
        if (r.ok) return r.str("text")
        if (r.code == "cancelled") return null
        throw ScanException(r.code, r.message)
    }
}

// ---------------------------------------------------------------- 长连接（KRSocketModule，异步多次）

/**
 * open {id, url, headers} → 多次 {event:"progress", type:"open"} / {event:"progress", type:"text", text}，
 * 终态 {event:"complete", code, reason} / {event:"error", message}；send {id, text}、close {id} 只发不收。
 * 连接按 id 存在原生的进程级表里：send / close 可能来自另一条通道的 Module 实例。
 */
class NativeSocketEngine(private val channel: NativeChannel) : SocketEngine {
    override fun open(request: SocketRequest, onEvent: (SocketEvent) -> Unit): SocketConnection {
        val id = Ids.short()
        val release = channel.call(M.SOCKET, "open", nativeArgs("id" to id, "url" to request.url, "headers" to request.headers)) { raw ->
            val e = NativeResult(parseNativeObject(raw))
            when (e.str("event")) {
                "progress" -> { onEvent(if (e.str("type") == "open") SocketEvent.Open else SocketEvent.Text(e.str("text"))); false }
                "complete" -> { onEvent(SocketEvent.Closed(e.long("code", 1000).toInt(), e.str("reason"))); true }
                else -> { onEvent(SocketEvent.Failed(e.str("message").ifBlank { "socket error" })); true }
            }
        }
        return object : SocketConnection {
            override fun send(text: String) = channel.post(M.SOCKET, "send", nativeArgs("id" to id, "text" to text))
            override fun close() {
                release()
                runCatching { channel.post(M.SOCKET, "close", nativeArgs("id" to id)) }
            }
        }
    }
}

// ---------------------------------------------------------------- 数据库（KRDatabaseModule，异步单次）

/**
 * query {db, sql, args:[]} → {ok:true, rows:[{列名: 值}]}；batch {db, statements:[{sql, args}]} → {ok:true}，失败整体回滚
 * 失败 {ok:false, code:"sql", message}。同一个库的调用在原生侧按到达顺序串行执行。
 */
class NativeSqlEngine(private val channel: NativeChannel) : SqlEngine {
    override suspend fun query(db: String, statement: Sql): List<JsonObject> {
        val r = channel.await(M.DATABASE, "query", nativeArgs("db" to db, "sql" to statement.sql, "args" to statement.args.map(::arg)))
        if (!r.ok) throw DatabaseException(r.message)
        return (r["rows"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
    }

    override suspend fun batch(db: String, statements: List<Sql>) {
        val r = channel.await(M.DATABASE, "batch", nativeArgs("db" to db, "statements" to statements.map { mapOf("sql" to it.sql, "args" to it.args.map(::arg)) }))
        if (!r.ok) throw DatabaseException(r.message)
    }

    private fun arg(v: Any?): Any? = if (v is Boolean) (if (v) 1 else 0) else v
}
