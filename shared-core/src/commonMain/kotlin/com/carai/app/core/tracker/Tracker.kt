package com.carai.app.core.tracker

import com.carai.app.core.log.Logger
import com.carai.app.core.time.AppClock

enum class TrackType { CUSTOM, CLICK, EXPOSURE, PAGE_VIEW, PAGE_LEAVE }

/** 一条埋点事件 */
data class TrackEvent(
    val name: String,
    val type: TrackType,
    val params: Map<String, Any?>,
    val timeMillis: Long,
)

/**
 * 埋点上报通道（SPI）。一个 Provider 对应一个统计 SDK / 上报方式：
 * - NativeTrackerProvider（uikit）：转发给原生 KRTrackerModule，宿主在原生侧接入神策 / 友盟 / Firebase 等
 * - [LogTrackerProvider]：打印日志（开发期）
 * - [MemoryTrackerProvider]：内存记录（单测 / 调试面板）
 * 自建上报（HTTP 批量）也实现这个接口即可。
 */
interface TrackerProvider {
    val name: String
    fun track(event: TrackEvent)
    fun setUserId(userId: String?) {}
    fun setCommonParams(params: Map<String, Any?>) {}
    fun flush() {}
}

/**
 * 埋点门面。业务只调这里，不直接依赖任何统计 SDK。
 * ```
 * tracker.click("home_login_btn")
 * tracker.track("order_pay", mapOf("amount" to 99, "channel" to "wx"))
 * tracker.pageView("home")          // BasePage 自动上报，一般不用手动调
 * ```
 * 事件名规范：小写字母开头，只含小写字母 / 数字 / 下划线，≤ 64 字符（不合规会告警但仍上报）。
 */
class Tracker(
    private val clock: AppClock,
    providers: List<TrackerProvider> = emptyList(),
) {
    private val log = Logger("Tracker")
    private var providers: List<TrackerProvider> = providers
    private val commonParams = LinkedHashMap<String, Any?>()

    /** 关闭后所有事件丢弃（如用户未同意隐私协议） */
    var enabled: Boolean = true

    fun addProvider(provider: TrackerProvider) {
        providers = providers + provider
        provider.setCommonParams(commonParams.toMap())
    }

    fun removeProvider(name: String) {
        providers = providers.filterNot { it.name == name }
    }

    fun track(name: String, params: Map<String, Any?> = emptyMap(), type: TrackType = TrackType.CUSTOM) {
        if (!enabled) return
        if (!NAME_REGEX.matches(name)) log.w("事件名不规范：$name")
        val event = TrackEvent(name, type, params, clock.nowMillis())
        providers.forEach { p ->
            try {
                p.track(event)
            } catch (e: Throwable) {
                log.e("provider ${p.name} 上报失败", e)
            }
        }
    }

    fun click(elementId: String, params: Map<String, Any?> = emptyMap()) =
        track(elementId, params, TrackType.CLICK)

    fun exposure(elementId: String, params: Map<String, Any?> = emptyMap()) =
        track(elementId, params, TrackType.EXPOSURE)

    fun pageView(page: String, params: Map<String, Any?> = emptyMap()) =
        track("page_view", params + ("page" to page), TrackType.PAGE_VIEW)

    fun pageLeave(page: String, durationMs: Long) =
        track("page_leave", mapOf("page" to page, "duration_ms" to durationMs), TrackType.PAGE_LEAVE)

    fun setUserId(userId: String?) = providers.forEach { it.setUserId(userId) }

    /** 公共参数：每个 Provider 自己负责把它合并进每条事件 */
    fun putCommonParams(params: Map<String, Any?>) {
        commonParams.putAll(params)
        val snapshot = commonParams.toMap()
        providers.forEach { it.setCommonParams(snapshot) }
    }

    fun flush() = providers.forEach { it.flush() }

    private companion object {
        val NAME_REGEX = Regex("[a-z][a-z0-9_]{0,63}")
    }
}

class LogTrackerProvider : TrackerProvider {
    private val log = Logger("Track")
    private var common: Map<String, Any?> = emptyMap()
    override val name = "log"
    override fun track(event: TrackEvent) = log.d("${event.type} ${event.name} ${event.params}")
    override fun setCommonParams(params: Map<String, Any?>) { common = params }
}

/** 内存记录最近 [capacity] 条事件 */
class MemoryTrackerProvider(private val capacity: Int = 200) : TrackerProvider {
    override val name = "memory"
    val events = ArrayDeque<TrackEvent>()
    var userId: String? = null
        private set
    var commonParams: Map<String, Any?> = emptyMap()
        private set

    override fun track(event: TrackEvent) {
        events.addLast(event)
        while (events.size > capacity) events.removeFirst()
    }
    override fun setUserId(userId: String?) { this.userId = userId }
    override fun setCommonParams(params: Map<String, Any?>) { commonParams = params }
}
