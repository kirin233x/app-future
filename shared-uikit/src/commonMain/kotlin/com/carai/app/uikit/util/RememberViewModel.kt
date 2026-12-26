package com.carai.app.uikit.util

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/**
 * 创建并持有 ViewModel。[create] 拿到的协程作用域在 [keys] 变化或页面离开时取消，ViewModel 里的请求和监听随之停止。
 * ```
 * val vm = rememberViewModel(id) { scope -> graph.community.postDetailViewModel(id, scope) }
 * val state by vm.state.collectAsState()
 * ```
 */
@Composable
fun <T : Any> rememberViewModel(vararg keys: Any?, create: (CoroutineScope) -> T): T {
    val parent = rememberSafeScope("viewmodel")
    val scope = remember(parent, *keys) { CoroutineScope(parent.coroutineContext + SupervisorJob(parent.coroutineContext[Job])) }
    DisposableEffect(scope) { onDispose { scope.cancel() } }
    return remember(scope) { create(scope) }
}
