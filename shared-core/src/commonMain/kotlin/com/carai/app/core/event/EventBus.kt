package com.carai.app.core.event

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.filterIsInstance

/**
 * 页面间事件（发帖成功刷新列表、切换车辆、点赞状态同步…）。
 *
 * - 事件是「发生了什么」的一次性通知；**状态**（登录态、当前车辆）仍用 StateFlow 放在 domain，不要用事件同步状态。
 * - 事件类型定义在发出它的模块里（domain 的事件放 domain），用 data class / object，便于 `events<T>()` 过滤。
 * - 没有订阅者时事件直接丢弃（不粘性）。
 *
 * ```
 * data class PostPublished(val id: String)
 * core.events.post(PostPublished(id))
 * LaunchedEffect(Unit) { core.events.events<PostPublished>().collect { paginator.refresh() } }
 * ```
 */
class EventBus {
    private val flow = MutableSharedFlow<Any>(extraBufferCapacity = 64)

    val all: SharedFlow<Any> = flow.asSharedFlow()

    /** 非挂起发送；缓冲满（极少见）时返回 false */
    fun post(event: Any): Boolean = flow.tryEmit(event)

    inline fun <reified T : Any> events(): Flow<T> = all.filterIsInstance<T>()
}
