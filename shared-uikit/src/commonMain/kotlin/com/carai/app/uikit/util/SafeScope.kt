package com.carai.app.uikit.util

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import com.carai.app.uikit.page.Kit
import com.carai.app.uikit.page.LocalPageLoad
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.cancellation.CancellationException

/**
 * 代替 rememberCoroutineScope：点击回调里的异常会上报，页面继续可用。
 * 页面打开期间发出的请求记到这次打开的追踪里（`core.tracer`）。
 * 直接用 rememberCoroutineScope 时，一个没捕获的异常会让整个页面停止重组（Android 显示错误页，iOS 进程退出）。
 */
@Composable
fun rememberSafeScope(where: String = "page"): CoroutineScope {
    val parent = rememberCoroutineScope()
    val trace = LocalPageLoad.current?.trace ?: EmptyCoroutineContext
    return remember(parent) {
        val context = parent.coroutineContext
        CoroutineScope(context + SupervisorJob(context[Job]) + Kit.core.crash.handler(where) + trace)
    }
}

/** 代替 LaunchedEffect：异常上报而不是让页面崩溃 */
@Composable
fun SafeLaunchedEffect(key: Any?, where: String = "effect", block: suspend CoroutineScope.() -> Unit) {
    LaunchedEffect(key) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Kit.core.crash.report(e, where)
        }
    }
}
