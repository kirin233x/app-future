package com.carai.app.android.view

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.FrameLayout
import com.airbnb.lottie.LottieAnimationView
import com.airbnb.lottie.LottieComposition
import com.airbnb.lottie.LottieCompositionFactory
import com.tencent.kuikly.core.render.android.export.IKuiklyRenderViewExport
import com.tencent.kuikly.core.render.android.export.KuiklyRenderCallback
import java.io.File
import java.io.FileInputStream
import java.io.IOException

/** Lottie 动画（共享层 AppLottie 的 Android 落地）。协议见 docs/modules/native-view.md，改动需三端同步 */
class KRLottieView(context: Context) : FrameLayout(context), IKuiklyRenderViewExport {
    private val main = Handler(Looper.getMainLooper())
    private val events = HashMap<String, KuiklyRenderCallback>()
    private val player = LottieAnimationView(context)
    private var source = ""
    private var failed = ""
    private var playing = false
    private var progress = -1f
    private var ready = false
    private var destroyed = false

    init {
        player.addAnimatorListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) { events["onFinish"]?.invoke(emptyMap<String, Any>()) }
        })
        // 默认实现遇到坏文件会直接崩溃
        player.setFailureListener { fail(it) }
        addView(player, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    @Suppress("UNCHECKED_CAST")
    override fun setProp(propKey: String, propValue: Any): Boolean {
        when (propKey) {
            "source" -> { source = propValue.toString(); main.post(::load) }
            "loop" -> player.repeatCount = if (propValue.toString() == "1") ValueAnimator.INFINITE else 0
            "speed" -> player.speed = propValue.toString().toFloat()
            "progress" -> { progress = propValue.toString().toFloat(); applyLater() }
            "playing" -> { playing = propValue.toString() == "1"; applyLater() }
            "onFinish", "onError" -> events[propKey] = propValue as KuiklyRenderCallback
            else -> return super.setProp(propKey, propValue)
        }
        return true
    }

    /** 等同一批属性都设置完再加载，保证回调已经就绪 */
    private fun load() {
        if (destroyed) return
        val path = source
        val task = try {
            if (path.startsWith("/")) LottieCompositionFactory.fromJsonInputStream(FileInputStream(File(path)), null)
            else LottieCompositionFactory.fromAsset(context, path)
        } catch (e: IOException) {
            return fail(e)
        }
        task.addListener { if (!destroyed && path == source) show(it) }
        task.addFailureListener { if (!destroyed && path == source) fail(it) }
    }

    private fun show(composition: LottieComposition) {
        player.setComposition(composition)
        ready = true
        apply()
    }

    private fun applyLater() { main.post(::apply) }

    private fun apply() {
        if (!ready || destroyed) return
        when {
            progress >= 0f -> { player.pauseAnimation(); player.progress = progress }
            !playing -> player.pauseAnimation()
            // 暂停过就接着播，播完的从头开始
            !player.isAnimating -> player.resumeAnimation()
        }
    }

    /** 任务刚好在注册监听时失败，库会通知两次，同一个文件只报一次 */
    private fun fail(error: Throwable) {
        if (failed == source) return
        failed = source
        events["onError"]?.invoke(mapOf("message" to error.toString()))
    }

    override fun onDestroy() {
        super.onDestroy()
        destroyed = true
        events.clear()
        main.removeCallbacksAndMessages(null)
        player.cancelAnimation()
    }

    companion object { const val VIEW_NAME = "KRLottieView" }
}
