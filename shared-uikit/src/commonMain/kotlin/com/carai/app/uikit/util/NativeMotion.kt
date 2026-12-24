package com.carai.app.uikit.util

import com.carai.app.uikit.theme.AppMotion
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import com.tencent.kuikly.compose.extension.nativeRef
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.core.base.Animation
import com.tencent.kuikly.core.base.Attr
import com.tencent.kuikly.core.base.DeclarativeBaseView
import com.tencent.kuikly.core.base.nativeCubic
import com.tencent.kuikly.core.manager.PagerManager

/** 原生动画的时长与曲线（三阶贝塞尔，y 可以大于 1 做出轻微回弹） */
@Immutable
class MotionCurve(val durationMs: Int, val x1: Float, val y1: Float, val x2: Float, val y2: Float, val delayMs: Int = 0, val loop: Boolean = false) {
    /** 同一曲线，推迟 [ms] 毫秒开始（依次入场） */
    fun delayed(ms: Int) = MotionCurve(durationMs, x1, y1, x2, y2, ms, loop)
    fun withDuration(ms: Int) = MotionCurve(ms, x1, y1, x2, y2, delayMs, loop)
    /** 无限循环，每轮从头开始。停下来要让节点离开组合，用 motion 包的 NativeLoop，不要直接用 */
    internal fun looping() = MotionCurve(durationMs, x1, y1, x2, y2, delayMs, loop = true)

    companion object {
        /** 快进慢停，与 AppMotion.enter 同一条曲线 */
        val Smooth = MotionCurve(300, 0.2f, 0f, 0f, 1f)
        /** 到位时轻微越过再收回 */
        val Bouncy = MotionCurve(360, 0.3f, 1.3f, 0.5f, 1f)
        val Quick = MotionCurve(150, 0.2f, 0f, 0f, 1f)
        val Linear = MotionCurve(300, 0f, 0f, 1f, 1f)
        /** 先慢后快，像被抛出去 */
        val Accelerate = MotionCurve(300, 0.5f, 0f, 1f, 0.6f)
    }
}

/**
 * 两个状态之间的动画交给系统执行：[key] 变化时，本节点 graphicsLayer 的透明度 / 位移 / 缩放 / 旋转从屏幕上的当前值过渡到新值。
 * 共享层只写一次终值、不逐帧计算，所以列表正在滑动、页面正在加载时也不会卡顿。点击区域立即按终值计算。
 * ```
 * Box(rememberNativeMotion(expanded).graphicsLayer { scaleX = if (expanded) 1f else 0.8f })
 * ```
 * - [key] 必须包含 graphicsLayer 用到的所有状态；graphicsLayer 里直接写终值，不要再套 animate*AsState。
 * - 状态要先在组合里取成局部 `val` 再给 graphicsLayer 用（`val on = expanded`）。lambda 里直接读 `by` 委托的状态，图层会抢在
 *   动画开关打开之前更新，偶发直接跳到终态。
 * - [key] 变了，图层的值也必须真的变，否则进行中的动画会被取消并停在半路。
 * - 这个节点的位置和大小不要同时变化，否则也会被一起动画。
 * - 不要加在懒加载列表项的最外层：滚动会改列表项的坐标，动画结束时可能停在屏幕外。外面再包一层 Box，参考 Reveal。
 * - 需要跟手，或要驱动颜色、尺寸、Canvas 时仍用 animate*AsState。
 */
@Composable
fun rememberNativeMotion(key: Any?, curve: MotionCurve = MotionCurve.Smooth): Modifier {
    val motion = remember { NativeMotion(key) }
    // 在本帧布局、绘制之前打开动画开关，绘制时写下去的终值就会由系统插值
    SideEffect { motion.begin(key, curve) }
    LaunchedEffect(key) {
        withFrameNanos { }
        motion.commit()
    }
    return motion.modifier
}

private class NativeMotion(private var key: Any?) {
    private var view: DeclarativeBaseView<*, *>? = null
    private var pending = false
    private var played = false
    val modifier = Modifier.nativeRef { view = this }

    fun begin(newKey: Any?, curve: MotionCurve) {
        if (newKey == key) return
        key = newKey
        // 上一次还没提交就又变了：先提交，否则两段动画同时开始，停在哪个终值不确定
        commit()
        val reduced = AppMotion.reduced
        if (played && PagerManager.getCurrentPager().pageData.isAndroid) stopRunning(curve)
        // 减弱动效：不打开动画开关，终值直接生效
        if (reduced) { played = false; return }
        set(curve.serialize())
        pending = true
        played = true
    }

    /**
     * Android 渲染层的动画每帧也走 setProp：旧动画还在跑时打开新动画，它写的中间值会被当成新动画的终值（停在半路，甚至类型转换崩溃）。
     * 清空动画开关会取消进行中的动画，但开关已经是空值，相同的值会被去重，所以先放一个不带属性的动画再清空。
     * 不按时长判断旧动画是否已结束：主线程卡顿时它会比预计的晚结束。
     */
    private fun stopRunning(curve: MotionCurve) {
        set(curve.serialize())
        set("")
    }

    fun commit() {
        if (!pending) return
        pending = false
        set("")
    }

    private fun set(animation: String) { view?.getViewAttr()?.setProp(Attr.StyleConst.ANIMATION, animation) }

    private fun MotionCurve.serialize(): String =
        Animation.nativeCubic(durationS = durationMs / 1000f, delayS = delayMs / 1000f, x1 = x1, y1 = y1, x2 = x2, y2 = y2, key = "").repeatForever(loop).toString()
}
