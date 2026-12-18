package com.carai.app.core.env

import com.carai.app.core.log.Logger
import com.carai.app.core.storage.KeyValueStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable

/** 常用环境 ID */
object EnvIds {
    /** 现网（生产） */
    const val PROD = "prod"
    /** 镜像（生产数据的隔离副本，验收用） */
    const val MIRROR = "mirror"
    /** 预发布 / 预生成 */
    const val PRE = "pre"
}

/**
 * 一套环境的配置。新增字段（如 IM 地址）放 [extras]，或直接加属性。
 */
@Serializable
data class AppEnvironment(
    val id: String,
    /** 展示名，如「现网」 */
    val name: String,
    val apiBaseUrl: String,
    val h5BaseUrl: String = "",
    val trackerUrl: String = "",
    val extras: Map<String, String> = emptyMap(),
) {
    fun extra(key: String): String? = extras[key]
}

/**
 * 环境管理：当前环境（可观察）+ 切换 + 持久化。
 *
 * - [switchable] = false（正式包）时永远是默认环境，忽略本地保存的选择
 * - 切换立即生效：HttpClient 用 `baseUrlProvider = { env.current.value.apiBaseUrl }` 每次请求取最新地址
 * - 切换会回调 [addListener]（AppGraph 在这里清理登录态，因为不同环境的 token 不通用）
 */
class EnvironmentManager(
    private val kv: KeyValueStore,
    val environments: List<AppEnvironment>,
    private val defaultId: String,
    val switchable: Boolean,
) {
    private val log = Logger("Env")
    private var listeners: List<(old: AppEnvironment, new: AppEnvironment) -> Unit> = emptyList()

    init {
        require(environments.isNotEmpty()) { "environments 不能为空" }
        require(environments.any { it.id == defaultId }) { "默认环境 $defaultId 不在列表中" }
    }

    private val _current = MutableStateFlow(resolveInitial())
    val current: StateFlow<AppEnvironment> = _current.asStateFlow()

    val isProd: Boolean get() = current.value.id == EnvIds.PROD

    fun find(id: String): AppEnvironment? = environments.firstOrNull { it.id == id }

    /** 切换环境；不可切换或 ID 不存在时返回 false */
    fun switchTo(id: String): Boolean {
        if (!switchable) {
            log.w("环境不可切换（正式包）")
            return false
        }
        val target = find(id) ?: return false
        val old = _current.value
        if (old.id == target.id) return true
        kv.putString(KEY, target.id)
        _current.value = target
        log.i("环境切换：${old.name} → ${target.name}")
        listeners.forEach { it(old, target) }
        return true
    }

    /** 恢复默认环境 */
    fun reset() {
        kv.remove(KEY)
        find(defaultId)?.let { if (it.id != _current.value.id) switchTo(it.id) }
    }

    fun addListener(listener: (old: AppEnvironment, new: AppEnvironment) -> Unit) {
        listeners = listeners + listener
    }

    private fun resolveInitial(): AppEnvironment {
        val saved = if (switchable) kv.getString(KEY)?.let { find(it) } else null
        return saved ?: find(defaultId)!!
    }

    private companion object {
        const val KEY = "current_env"
    }
}
