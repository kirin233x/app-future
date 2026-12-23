package com.carai.app.core.update

import com.carai.app.core.storage.KeyValueStore
import com.carai.app.core.time.AppClock
import kotlinx.serialization.Serializable

/** 版本号比较：按点分段比数字，段数不同时补 0；`1.2.0-beta` 的后缀忽略 */
object Versions {
    fun compare(a: String, b: String): Int {
        val x = parts(a)
        val y = parts(b)
        for (i in 0 until maxOf(x.size, y.size)) {
            val c = x.getOrElse(i) { 0 }.compareTo(y.getOrElse(i) { 0 })
            if (c != 0) return c
        }
        return 0
    }

    private fun parts(v: String) = v.trim().removePrefix("v").substringBefore('-').split('.').map { s -> s.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
}

/** 服务端下发的版本信息（远程配置里的一项，按平台分别下发） */
@Serializable
data class UpdateInfo(
    val latest: String = "",
    /** 低于它的版本必须升级后才能使用（接口不兼容、严重安全问题时才动用） */
    val minSupported: String = "",
    val notes: String = "",
    /** 应用商店页面；安装包只从商店下载 */
    val url: String = "",
)

sealed interface UpdateState {
    data object UpToDate : UpdateState
    data class Available(val info: UpdateInfo) : UpdateState
    data class Required(val info: UpdateInfo) : UpdateState
}

/** 升级检查：强制升级每次都拦，可选升级同一个版本 [remindIntervalMs] 内只提示一次 */
class UpdateChecker(
    private val kv: KeyValueStore,
    private val clock: AppClock,
    private val current: String,
    private val remindIntervalMs: Long = 3L * 24 * 3600_000,
) {
    fun check(info: UpdateInfo): UpdateState = when {
        current.isBlank() || info.url.isBlank() -> UpdateState.UpToDate
        info.minSupported.isNotBlank() && Versions.compare(current, info.minSupported) < 0 -> UpdateState.Required(info)
        info.latest.isNotBlank() && Versions.compare(current, info.latest) < 0 -> UpdateState.Available(info)
        else -> UpdateState.UpToDate
    }

    /** 自动检查时是否弹出；用户在设置里手动检查不受限制 */
    fun shouldRemind(info: UpdateInfo): Boolean =
        kv.getString(KEY_VERSION) != info.latest || clock.nowMillis() - kv.getLong(KEY_TIME, 0) >= remindIntervalMs

    /** 用户点了「以后再说」 */
    fun postpone(info: UpdateInfo) {
        kv.putString(KEY_VERSION, info.latest)
        kv.putLong(KEY_TIME, clock.nowMillis())
    }

    private companion object {
        const val KEY_VERSION = "update.postponed"
        const val KEY_TIME = "update.postponedAt"
    }
}
