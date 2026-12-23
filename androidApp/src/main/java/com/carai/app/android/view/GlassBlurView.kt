package com.carai.app.android.view

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.os.Build
import android.view.View
import android.view.ViewTreeObserver
import androidx.annotation.RequiresApi
import com.tencent.kuikly.core.render.android.export.IKuiklyRenderViewExport

/**
 * 毛玻璃，同名替换 Kuikly 自带的 KRBlurView（共享层 GlassBackground 使用）。
 * 自带实现每一帧都在主线程用软件画布把背后的整个页面重画一遍，列表滑动会明显掉帧；这里把背后内容录成 RenderNode，
 * 只引用各 View 已有的绘制结果，模糊由 GPU 完成。需要 Android 12，更低版本共享层不会创建它，直接用不透明底。
 */
class GlassBlurView(context: Context) : View(context), IKuiklyRenderViewExport {
    private var targetTag = 0
    private var radius = 0f
    private val node: RenderNode? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) RenderNode("CarAIGlass") else null
    private val mine = IntArray(2)
    private val theirs = IntArray(2)
    private var observer: ViewTreeObserver? = null

    // 背后内容这一帧有变化才重录；不能无条件 invalidate，否则页面静止时也会一直出帧
    private val preDraw = ViewTreeObserver.OnPreDrawListener {
        if (target()?.isDirty == true) invalidate()
        true
    }

    override fun setProp(propKey: String, propValue: Any): Boolean = when (propKey) {
        "blurRadius" -> { radius = (propValue as Number).toFloat() * BLUR_SCALE * resources.displayMetrics.density; applyEffect(); true }
        "targetBlurViewNativeRefs" -> { targetTag = propValue.toString().substringBefore('|').toIntOrNull() ?: 0; invalidate(); true }
        else -> super.setProp(propKey, propValue)
    }

    private fun target(): View? = if (targetTag == 0) null else kuiklyRenderContext?.getView(targetTag)

    private fun applyEffect() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) node?.setRenderEffect(if (radius > 0) RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP) else null)
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        observer = viewTreeObserver.also { it.addOnPreDrawListener(preDraw) }
    }

    override fun onDetachedFromWindow() {
        observer?.takeIf { it.isAlive }?.removeOnPreDrawListener(preDraw)
        observer = null
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val target = target()?.takeIf { it.width > 0 && it.height > 0 } ?: return
        if (width == 0 || height == 0) return
        getLocationInWindow(mine)
        target.getLocationInWindow(theirs)
        val dx = (theirs[0] - mine[0]).toFloat()
        val dy = (theirs[1] - mine[1]).toFloat()
        if (canvas.isHardwareAccelerated && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) drawGpu(canvas, target, dx, dy) else drawSoftware(canvas, target, dx, dy)
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun drawGpu(canvas: Canvas, target: View, dx: Float, dy: Float) {
        val n = node ?: return
        n.setPosition(0, 0, width, height)
        val recording = n.beginRecording()
        try {
            recording.translate(dx, dy)
            target.draw(recording)
        } finally {
            n.endRecording()
        }
        canvas.drawRenderNode(n)
    }

    /** 只在页面被画到软件画布时走到（截图、预览工具），用缩小再放大近似模糊 */
    private fun drawSoftware(canvas: Canvas, target: View, dx: Float, dy: Float) {
        val small = Bitmap.createBitmap(width / SHRINK + 1, height / SHRINK + 1, Bitmap.Config.ARGB_8888)
        Canvas(small).apply {
            scale(1f / SHRINK, 1f / SHRINK)
            translate(dx, dy)
            target.draw(this)
        }
        canvas.save()
        canvas.scale(SHRINK.toFloat(), SHRINK.toFloat())
        canvas.drawBitmap(small, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG))
        canvas.restore()
        small.recycle()
    }

    companion object {
        const val VIEW_NAME = "KRBlurView"
        // 共享层的半径按 iOS 的 0~10 约定，换算成 dp 后观感接近
        private const val BLUR_SCALE = 3f
        private const val SHRINK = 16
    }
}
