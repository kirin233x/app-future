package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.net.isCircuitOpen
import com.carai.app.core.cache.KeptData
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.onFailure
import com.carai.app.core.result.onSuccess
import com.carai.app.uikit.i18n.LocalAppLanguage
import com.carai.app.uikit.page.LocalPageLoad
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext

/** 一份「进页面就加载」的数据：值 + 加载中 + 错误。已有数据时刷新失败不清空，只提示。值为 null 等于还没加载完，「没找到」要返回 Failure */
@Stable
class Resource<T> internal constructor() {
    var value by mutableStateOf<T?>(null)
        private set
    var error by mutableStateOf<AppError?>(null)
        private set
    /** 已经有内容，正在重新请求；下拉刷新的转圈看它 */
    var refreshing by mutableStateOf(false)
        private set
    internal var version by mutableStateOf(0)

    /** 直接给 [StateView] 用 */
    val loadState: LoadState
        get() = LoadState.of(value, error)

    fun reload() {
        error = null
        version++
    }

    /** 本地修改（点赞等），不重新请求 */
    fun update(newValue: T) { value = newValue }

    internal suspend fun collect(source: Flow<AppResult<T>>) {
        refreshing = version > 0 && value != null
        try {
            source.collect { r -> r.onSuccess { value = it; error = null }.onFailure { error = it } }
        } finally {
            refreshing = false
        }
    }
}

/**
 * 加载单个对象（列表用 Paginator）。[keys] 或 App 语言变化时清空并重新加载，离开页面自动取消。
 * ```
 * val product = rememberResource(id) { graph.mall.mallRepository.product(id) }
 * StateView(product.loadState, onRetry = product::reload) { ProductDetail(product.value!!) }
 * ```
 */
@Composable
fun <T> rememberResource(vararg keys: Any?, load: suspend () -> AppResult<T>): Resource<T> =
    rememberResourceFlow(*keys) { flow { emit(load()) } }

/** 数据源为 Flow 的版本：配合「先缓存后网络」 */
@Composable
fun <T> rememberResourceFlow(vararg keys: Any?, load: () -> Flow<AppResult<T>>): Resource<T> {
    // 换语言后重新加载：服务端按 Accept-Language 返回文案
    val resource = remember(LocalAppLanguage.current, *keys) { Resource<T>() }
    val trace = LocalPageLoad.current?.trace ?: EmptyCoroutineContext
    val overlay = LocalOverlay.current
    // 首次加载失败由 StateView 显示整页错误；已经有内容的只提示一下。熔断是后台的事，不打扰用户
    LaunchedEffect(resource, resource.error) { resource.error?.let { if (resource.value != null && !it.isCircuitOpen) overlay.showError(it) } }
    LaunchedEffect(resource, resource.version) { withContext(trace) { resource.collect(load()) } }
    return resource
}

/**
 * 全 App 共用的数据（[KeptData]）：已经加载过的马上显示，不请求、不出现加载中；`reload()` 才重新请求。
 * ```
 * val models = rememberKept(graph.carSale.models)
 * RefreshList(models.refreshing, models::reload) { … }
 * ```
 */
@Composable
fun <T : Any> rememberKept(kept: KeptData<T>): Resource<T> {
    val resource = remember(LocalAppLanguage.current, kept) { Resource<T>().apply { kept.current?.let(::update) } }
    val overlay = LocalOverlay.current
    LaunchedEffect(resource, resource.error) { resource.error?.let { if (resource.value != null && !it.isCircuitOpen) overlay.showError(it) } }
    LaunchedEffect(resource, resource.version) { resource.collect(flow { emit(if (resource.version == 0) kept.ensure() else kept.refresh()) }) }
    // 别的页面刷新了，这里跟着变
    LaunchedEffect(resource) { kept.view { it }.collect { v -> if (v != null && v == kept.current) resource.update(v) } }
    return resource
}
