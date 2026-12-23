package com.carai.app.android.host

import android.app.Activity
import androidx.core.util.Consumer
import androidx.window.java.layout.WindowInfoTrackerCallbackAdapter
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import androidx.window.layout.WindowLayoutInfo

/**
 * 折叠屏铰链监听（Jetpack WindowManager）。窗口尺寸变化 Kuikly 自己会处理，这里只补它没有的铰链状态与折痕位置。
 * 坐标是窗口内的 dp。共享层对应 uikit 的 HostFold。
 */
internal class FoldObserver(private val activity: Activity, private val onChange: (state: String, x: Float, y: Float, w: Float, h: Float) -> Unit) {
    // 系统组件异常的机型上拿不到折叠信息，当成普通手机
    private val tracker = runCatching { WindowInfoTrackerCallbackAdapter(WindowInfoTracker.getOrCreate(activity)) }.getOrNull()
    private val listener = Consumer<WindowLayoutInfo> { emit(it) }

    fun start() { runCatching { tracker?.addWindowLayoutInfoListener(activity, activity.mainExecutorCompat(), listener) } }
    fun stop() { runCatching { tracker?.removeWindowLayoutInfoListener(listener) } }

    private fun emit(info: WindowLayoutInfo) {
        val fold = info.displayFeatures.filterIsInstance<FoldingFeature>().firstOrNull()
        if (fold == null) { onChange("none", 0f, 0f, 0f, 0f); return }
        val d = activity.resources.displayMetrics.density
        val b = fold.bounds
        val state = if (fold.state == FoldingFeature.State.HALF_OPENED) "half" else "open"
        onChange(state, b.left / d, b.top / d, b.width() / d, b.height() / d)
    }

    private fun Activity.mainExecutorCompat() = androidx.core.content.ContextCompat.getMainExecutor(this)
}
