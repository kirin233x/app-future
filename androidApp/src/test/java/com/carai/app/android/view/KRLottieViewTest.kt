package com.carai.app.android.view

import android.app.Activity
import android.app.Application
import android.os.Looper
import com.airbnb.lottie.LottieAnimationView
import com.tencent.kuikly.core.render.android.export.KuiklyRenderCallback
import java.io.File
import java.time.Duration
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowChoreographer

/** 播放、暂停、播完、坏文件；示例文件在 assets/lottie */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class KRLottieViewTest {
    private val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    private var finished = 0
    private var errors = 0

    private fun open(source: String, loop: Boolean, playing: Boolean = true, progress: Float = -1f): KRLottieView {
        val view = KRLottieView(activity)
        activity.setContentView(view)
        view.setProp("onFinish", object : KuiklyRenderCallback { override fun invoke(result: Any?) { finished++ } })
        view.setProp("onError", object : KuiklyRenderCallback { override fun invoke(result: Any?) { errors++ } })
        view.setProp("loop", if (loop) 1 else 0)
        view.setProp("speed", 1f)
        view.setProp("progress", progress)
        view.setProp("playing", if (playing) 1 else 0)
        view.setProp("source", source)
        // 解析在后台线程，等它把结果交回主线程
        val player = view.player()
        val before = errors
        repeat(100) { if (player.composition == null && errors == before) { Thread.sleep(20); run(16) } }
        return view
    }

    private fun KRLottieView.player() = getChildAt(0) as LottieAnimationView
    private fun run(ms: Long) = repeat((ms / FRAME).toInt()) { shadowOf(Looper.getMainLooper()).idleFor(FRAME, TimeUnit.MILLISECONDS) }

    @Before
    fun controlFrames() {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(FRAME))
    }

    @Test
    fun reportsFinishOnce() {
        open("lottie/success.json", loop = false)
        run(3000)
        assertEquals(1, finished)
        assertEquals(0, errors)
    }

    @Test
    fun loopKeepsPlayingUntilPaused() {
        val view = open("lottie/charging.json", loop = true)
        // 一轮 2 秒，这时在第二轮。不能跑更久：Robolectric 把无限循环换成了只重复一次
        run(3000)
        assertTrue(view.player().isAnimating)
        assertEquals(0, finished)
        view.setProp("playing", 0)
        run(50)
        assertFalse(view.player().isAnimating)
    }

    @Test
    fun staysAtGivenProgress() {
        val view = open("lottie/success.json", loop = false, playing = false, progress = 0.4f)
        run(1000)
        assertEquals(0.4f, view.player().progress, 0.02f)
        assertEquals(0, finished)
    }

    @Test
    fun reportsMissingAndBrokenFiles() {
        open("lottie/not_exist.json", loop = true)
        assertEquals(1, errors)
        open("/not/exist.json", loop = true)
        assertEquals(2, errors)
        val broken = File.createTempFile("broken", ".json").apply { writeText("{ 不是动画"); deleteOnExit() }
        errors = 0
        open(broken.path, loop = true)
        assertEquals(1, errors)
    }

    private companion object { const val FRAME = 16L }
}
