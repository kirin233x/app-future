package com.carai.app.core.config

import com.carai.app.core.json.AppJson
import com.carai.app.core.json.asString
import com.carai.app.core.log.Logger
import com.carai.app.core.result.AppResult
import com.carai.app.core.storage.KeyValueStore
import com.carai.app.core.storage.getObject
import com.carai.app.core.storage.putObject
import com.carai.app.core.time.AppClock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** 一个配置项。[default] 必须是「服务端完全不可用时也能正常工作」的值 */
class ConfigKey<T>(val name: String, val default: T, internal val parse: (JsonElement) -> T?) {
    companion object {
        fun bool(name: String, default: Boolean) = ConfigKey(name, default) {
            when (it.asString()?.lowercase()) { "true", "1" -> true; "false", "0" -> false; else -> null }
        }
        fun int(name: String, default: Int) = ConfigKey(name, default) { it.asString()?.toDoubleOrNull()?.toInt() }
        fun string(name: String, default: String) = ConfigKey(name, default) { it.asString() }
        fun <T> json(name: String, default: T, serializer: KSerializer<T>) =
            ConfigKey(name, default) { runCatching { AppJson.decodeFromJsonElement(serializer, it) }.getOrNull() }
    }
}

/** 启动时用哪份配置 */
enum class ConfigBase { LATEST, /** 上次启动成功时用的 */ VERIFIED, /** 全部用内置默认值 */ DEFAULTS }

/**
 * 远程配置与功能开关：不发版就能关掉有问题的功能、调参数、灰度。
 * 优先级：本地覆盖（调试面板）→ 服务端 → [ConfigKey.default]。格式不对的值按默认值处理，不会崩溃。
 *
 * ```
 * if (graph.remoteConfig[Flags.GENUI]) { ... }
 * val enabled by graph.remoteConfig.flow(Flags.GENUI).collectAsState(Flags.GENUI.default)
 * ```
 * 新配置让 App 一打开就崩溃时，由 [base] 退回上次验证过的或内置默认值；有问题的那份 24 小时内不再采用，除非服务端改了内容。
 * 上次拿到的配置持久化在本地，启动立即可用；[fetch] 失败时继续用旧的。
 */
class RemoteConfig(
    private val kv: KeyValueStore,
    private val clock: AppClock,
    private val overridable: Boolean,
    private val base: ConfigBase = ConfigBase.LATEST,
    private val fetch: suspend () -> AppResult<JsonObject>,
) {
    private val log = Logger("RemoteConfig")
    private val _remote = MutableStateFlow(initial())
    /** 启动时用的那份；运行中途更新的还没经过启动考验 */
    private val loaded = _remote.value
    private val _overrides = MutableStateFlow(if (overridable) kv.getObject<JsonObject>(KEY_OVERRIDES) ?: JsonObject(emptyMap()) else JsonObject(emptyMap()))
    private val _values = MutableStateFlow(merged())
    /** 生效中的全部配置（不含默认值） */
    val values: StateFlow<JsonObject> = _values.asStateFlow()
    /** 本地覆盖的配置名 */
    val overrides: Set<String> get() = _overrides.value.keys

    operator fun <T> get(key: ConfigKey<T>): T = _values.value.read(key)

    fun <T> flow(key: ConfigKey<T>): Flow<T> = _values.map { it.read(key) }.distinctUntilChanged()

    /** 距上次成功不足 [minIntervalMs] 时不请求（回到前台会频繁调用） */
    suspend fun refresh(minIntervalMs: Long = 0): Boolean {
        val now = clock.nowMillis()
        val last = kv.getLong(KEY_TIME, 0)
        if (minIntervalMs > 0 && now - last in 0 until minIntervalMs) return true
        return when (val r = fetch()) {
            is AppResult.Success -> {
                if (isRejected(r.value, now)) return true.also { log.w("skip rejected config") }
                _remote.value = r.value
                kv.putObject(KEY_VALUES, r.value)
                kv.putLong(KEY_TIME, now)
                _values.value = merged()
                true
            }
            is AppResult.Failure -> { log.w("refresh failed: ${r.error.message}"); false }
        }
    }

    /** 调试包：本地强制某个值；null = 取消覆盖 */
    fun override(name: String, value: String?) {
        if (!overridable) return
        _overrides.value = JsonObject(if (value == null) _overrides.value - name else _overrides.value + (name to JsonPrimitive(value)))
        kv.putObject(KEY_OVERRIDES, _overrides.value)
        _values.value = merged()
    }

    /** 用这份配置启动成功了，记下来，出问题时退回到它。安全模式用的是内置默认值，不能盖掉原来验证过的 */
    fun markVerified() { if (base == ConfigBase.LATEST) kv.putObject(KEY_VERIFIED, loaded) }

    private fun initial(): JsonObject {
        val empty = JsonObject(emptyMap())
        val latest = kv.getObject<JsonObject>(KEY_VALUES) ?: empty
        if (base == ConfigBase.LATEST) return latest
        val verified = kv.getObject<JsonObject>(KEY_VERIFIED) ?: empty
        if (latest != verified) {
            log.w("reject latest config")
            kv.putObject(KEY_REJECTED, latest)
            kv.putLong(KEY_REJECTED_TIME, clock.nowMillis())
            kv.putObject(KEY_VALUES, verified)
        }
        return if (base == ConfigBase.VERIFIED) verified else empty
    }

    private fun isRejected(value: JsonObject, now: Long) = value == kv.getObject<JsonObject>(KEY_REJECTED) && now - kv.getLong(KEY_REJECTED_TIME, 0) in 0 until REJECT_MS

    private fun merged() = JsonObject(_remote.value + _overrides.value)

    private fun <T> JsonObject.read(key: ConfigKey<T>): T = this[key.name]?.let(key.parse) ?: key.default

    private companion object {
        const val KEY_VALUES = "config.values"
        const val KEY_OVERRIDES = "config.overrides"
        const val KEY_TIME = "config.time"
        const val KEY_VERIFIED = "config.verified"
        const val KEY_REJECTED = "config.rejected"
        const val KEY_REJECTED_TIME = "config.rejected_time"
        const val REJECT_MS = 24 * 3_600_000L
    }
}
