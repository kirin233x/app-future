package com.carai.app.android.crash

import android.app.Activity
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import com.carai.app.android.BuildConfig
import com.carai.app.android.host.HostRuntime
import java.util.WeakHashMap

/**
 * 决定一个 Kuikly 页面出异常后要不要盖上错误页。
 * 首帧失败：页面是白的，一定要显示。首帧之后的异常（多为点击回调）页面往往还能用：
 * 调试包显示堆栈便于发现，正式包只记录；同一页面反复出错才认为已经坏了。
 */
internal class PageErrorGuard(private val activity: Activity) {
    /** 首帧是否已经成功（onPageLoadComplete） */
    @Volatile var loaded = false
    private var count = 0
    private var page: ErrorPage? = null

    init { guards[activity] = this }

    /** 任意线程可调用 */
    fun onError(e: Throwable) = activity.runOnUiThread {
        count++
        val broken = !loaded || BuildConfig.DEBUG || count >= MAX_SILENT
        if (broken && page == null && !activity.isFinishing) show(e)
    }

    private fun show(e: Throwable) {
        val stack = if (BuildConfig.DEBUG) e.stackTraceToString() else null
        val view = ErrorPage(activity, stack, onRetry = { activity.recreate() }, onDismiss = ::dismiss)
        activity.addContentView(view, ViewGroup.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        page = view
    }

    private fun dismiss() {
        page?.let { (it.parent as? ViewGroup)?.removeView(it) }
        page = null
    }

    companion object {
        private const val MAX_SILENT = 3
        private val guards = WeakHashMap<Activity, PageErrorGuard>()

        /** 页面协程（点击、LaunchedEffect）抛出异常：Compose 已停止重组，页面不会再响应，一律盖上错误页。前台不是 Kuikly 页面时返回 false */
        fun onPageDead(e: Throwable): Boolean {
            val guard = HostRuntime.currentActivity?.let { guards[it] } ?: return false
            guard.loaded = false
            guard.onError(e)
            return true
        }
    }
}
