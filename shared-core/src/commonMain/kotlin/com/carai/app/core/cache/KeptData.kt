package com.carai.app.core.cache

import com.carai.app.core.net.OrderedState
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.onSuccess
import com.carai.app.core.time.AppClock
import com.carai.app.core.time.SystemClock
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 全 App 共用的一份数据：第一次用到时加载，之后切 Tab、开新页面都直接用，不再请求。
 * 这几种情况会重新请求：用户下拉（[refresh]）、数据已经变了（[expire] 之后下次用到时）、[key] 变了（换账号、换语言），
 * 以及页面看得见时在后台静默更新（[freshen]，配合 uikit 的 `KeepFresh`）。
 * ```
 * val models = KeptData({ i18n.language.value }) { repo.models() }     // 放在模块的 XxxGraph 里
 * val r = rememberKept(graph.carSale.models)                            // 页面里，见 uikit 的 Resource
 * ```
 * 要存到磁盘、下次启动还能看的用 [CacheStore]；分页列表用 Paginator。
 */
class KeptData<T : Any>(private val key: () -> Any? = { null }, private val clock: AppClock = SystemClock, private val load: suspend () -> AppResult<T>) {
    private class State<T>(val key: Any?, val value: T?, val expired: Boolean = false, val loadedAt: Long = 0)

    private val data = OrderedState<State<T>>(State(null, null))
    private val loading = Mutex()

    /** 现在有的，不请求。换了账号或语言以后是 null */
    val current: T? get() = data.value.let { s -> s.value.takeIf { s.key == key() } }

    /** 给页面观察的一部分；没有数据时传 null */
    fun <R> view(pick: (T?) -> R): StateFlow<R> = data.view { pick(it.value) }

    /** 有就直接用，没有或过期了才请求。几个地方同时要，只请求一次 */
    suspend fun ensure(): AppResult<T> = kept() ?: loading.withLock { kept() ?: refresh() }

    /** 静默更新：不到 [maxAgeMillis] 的直接用，更旧的重新请求。期间和失败时都照样是原来的数据，不影响界面 */
    suspend fun freshen(maxAgeMillis: Long): AppResult<T> = fresh(maxAgeMillis) ?: loading.withLock { fresh(maxAgeMillis) ?: refresh() }

    /** 系统时间被往回调过时，时间差是负的，也当作旧的 */
    private fun fresh(maxAgeMillis: Long) = kept()?.takeIf { clock.nowMillis() - data.value.loadedAt in 0 until maxAgeMillis }

    private fun kept(): AppResult<T>? = data.value.takeIf { it.key == key() && !it.expired }?.value?.let { AppResult.Success(it) }

    /** 一定重新请求；失败时原来的数据还在 */
    suspend fun refresh(): AppResult<T> {
        val started = key()
        val ticket = data.start()
        return load().onSuccess { v -> data.commit(DATA, ticket) { if (key() == started) State(started, v, loadedAt = clock.nowMillis()) else null } }
    }

    /** 本地改了其中一部分，不用重新请求 */
    fun update(change: (T) -> T) { data.edit(DATA) { s -> s.value?.let { State(s.key, change(it), s.expired, s.loadedAt) } } }

    /** 可能已经变了（比如去网页付了款）：先照样显示，下次用到时重新请求 */
    fun expire() { data.update { State(it.key, it.value, expired = true, loadedAt = it.loadedAt) } }

    /** 退出登录时清空。之前发出的请求晚到也不会写回来 */
    fun clear() { data.edit(DATA) { State(null, null) } }

    private companion object { const val DATA = "data" }
}
