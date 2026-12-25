package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.onFailure
import com.carai.app.core.result.onSuccess
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/** 一份「进页面就加载」的数据：值 + 加载中 + 错误。已有数据时刷新失败不清空。值为 null 等于还没加载完，「没找到」要返回 Failure */
@Stable
class Resource<T> internal constructor() {
    var value by mutableStateOf<T?>(null)
        private set
    var error by mutableStateOf<AppError?>(null)
        private set
    internal var version by mutableStateOf(0)

    /** 直接给 [StateView] 用 */
    val loadState: LoadState
        get() = when {
            value != null -> LoadState.Content
            error != null -> LoadState.Error(error!!)
            else -> LoadState.Loading
        }

    fun reload() {
        error = null
        version++
    }

    /** 本地修改（点赞等），不重新请求 */
    fun update(newValue: T) { value = newValue }

    internal suspend fun collect(source: Flow<AppResult<T>>) = source.collect { r ->
        r.onSuccess { value = it; error = null }.onFailure { error = it }
    }
}

/**
 * 加载单个对象（列表用 Paginator）。[keys] 变化时清空并重新加载，离开页面自动取消。
 * ```
 * val product = rememberResource(id) { graph.mallRepository.product(id) }
 * StateView(product.loadState, onRetry = product::reload) { ProductDetail(product.value!!) }
 * ```
 */
@Composable
fun <T> rememberResource(vararg keys: Any?, load: suspend () -> AppResult<T>): Resource<T> =
    rememberResourceFlow(*keys) { flow { emit(load()) } }

/** 数据源为 Flow 的版本：配合「先缓存后网络」 */
@Composable
fun <T> rememberResourceFlow(vararg keys: Any?, load: () -> Flow<AppResult<T>>): Resource<T> {
    val resource = remember(*keys) { Resource<T>() }
    LaunchedEffect(resource, resource.version) { resource.collect(load()) }
    return resource
}
