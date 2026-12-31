package com.carai.app.android.view.scene3d

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.Choreographer
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.TextureView
import android.widget.FrameLayout
import androidx.annotation.VisibleForTesting
import com.tencent.kuikly.core.render.android.css.ktx.toDpF
import com.tencent.kuikly.core.render.android.css.ktx.toPxF
import com.tencent.kuikly.core.render.android.export.IKuiklyRenderViewExport
import com.tencent.kuikly.core.render.android.export.KuiklyRenderCallback
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.util.concurrent.Executors
import org.json.JSONArray
import org.json.JSONObject

/** 3D 模型（共享层 Scene3D 的 Android 落地）。协议见 docs/modules/scene3d.md，改动需三端同步 */
class KRScene3DView(context: Context) : FrameLayout(context), IKuiklyRenderViewExport {
    private class Anchor(val id: String, val point: FloatArray)

    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val events = HashMap<String, KuiklyRenderCallback>()
    private val orbit = OrbitCamera()
    private val canvas = SceneCanvas()
    private var renderer: SceneRenderer? = null
    private var model = ""
    private var manifest = ""
    private var ready = false
    private var destroyed = false
    private var animate = true
    private var environment = ""
    private var background = "transparent"
    private var rotations = JSONArray()
    private var texture: JSONObject? = null
    // 主线程写，合成线程读
    @Volatile private var textureVersion = 0
    private var anchors = emptyList<Anchor>()
    private var cameraSet = false
    private var frameQueued = false
    private var lastFrame = 0L
    private var picking = 0
    private var moving = false

    private val frame = Choreographer.FrameCallback(::onFrame)

    // ---- 协议 ----

    @Suppress("UNCHECKED_CAST")
    override fun setProp(propKey: String, propValue: Any): Boolean {
        when (propKey) {
            // 等同一批属性都设置完再启动，保证回调已经就绪
            "model" -> { model = propValue.toString(); main.post(::start) }
            "animate" -> animate = propValue.toString() == "1"
            "scene" -> JSONObject(propValue.toString()).let { setScene(it.getString("environment"), it.optString("background", "skybox")) }
            "camera" -> { val json = JSONObject(propValue.toString()); orbit.set(json, animate && cameraSet && !json.optBoolean("jump")); cameraSet = true; requestFrame() }
            "move" -> { orbit.move(JSONObject(propValue.toString()), animate); requestFrame() }
            "rotations" -> { rotations = JSONArray(propValue.toString()); if (ready) applyRotations(animate) }
            "texture" -> { texture = JSONObject(propValue.toString()); if (ready) applyTexture {} }
            "anchors" -> { anchors = parseAnchors(JSONArray(propValue.toString())); emitAnchors() }
            "onReady", "onError", "onTap", "onAnchors" -> events[propKey] = propValue as KuiklyRenderCallback
            else -> return super.setProp(propKey, propValue)
        }
        return true
    }

    override fun call(method: String, params: String?, callback: KuiklyRenderCallback?): Any? {
        if (method != "pick") return super.call(method, params, callback)
        val (x, y) = params.orEmpty().split(',').map { kuiklyRenderContext.toPxF(it.toFloat()) }
        pick(x, y) { callback?.invoke(mapOf("node" to it)) }
        return null
    }

    override fun onDestroy() {
        super.onDestroy()
        destroyed = true
        events.clear()
        Choreographer.getInstance().removeFrameCallback(frame)
        main.removeCallbacksAndMessages(null)
        worker.shutdown()
        renderer?.destroy()
        renderer = null
    }

    private fun parseAnchors(items: JSONArray) = (0 until items.length()).map { i ->
        val item = items.getJSONObject(i)
        val at = item.getJSONArray("position")
        Anchor(item.getString("id"), FloatArray(3) { at.getDouble(it).toFloat() })
    }

    private fun emit(name: String, data: Map<String, Any>) { events[name]?.invoke(data) }

    private fun fail(message: String) = emit("onError", mapOf("message" to message))

    // ---- 加载 ----

    private fun start() {
        if (renderer != null || destroyed) return
        val surface = TextureView(context)
        // 设备不支持时抛的是 Error（so 加载不了、没有 OpenGL ES 3），也要接住：显示备用图片，不能闪退
        renderer = try {
            createRenderer(surface, ::requestFrame)
        } catch (e: Throwable) {
            return fail("3D 不可用：$e")
        }
        addView(surface, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        applyScene()
        background({ open("$model/model.json").use { it.readBytes().decodeToString() } to read("$model/model.glb") }) { (json, glb) ->
            manifest = json
            if (renderer?.loadModel(glb) != true) return@background fail("模型打不开：$model")
            requestFrame()
        }
    }

    private fun setScene(environment: String, background: String) {
        val changed = environment != this.environment
        this.environment = environment
        this.background = background
        renderer?.setBackground(background)
        if (changed) applyScene()
        requestFrame()
    }

    private fun applyScene() {
        val dir = environment
        val target = renderer ?: return
        target.setBackground(background)
        if (dir.isEmpty()) return
        background({ Triple(read("$dir/ibl.ktx"), read("$dir/skybox.ktx"), JSONObject(open("$dir/env.json").use { it.readBytes().decodeToString() })) }) { (ibl, sky, info) ->
            // 连续切换时只用最后一个
            if (dir == environment) { renderer?.setEnvironment(ibl, sky, info); requestFrame() }
        }
    }

    /** 模型解码完成后：先摆好姿势和涂装，再告诉界面，避免先闪一下白车 */
    private fun onModelReady() {
        ready = true
        applyRotations(false)
        applyTexture { emit("onReady", mapOf("manifest" to manifest)); emitAnchors() }
    }

    private fun applyRotations(animate: Boolean) {
        for (i in 0 until rotations.length()) {
            val r = rotations.getJSONObject(i)
            val axis = r.getJSONArray("axis")
            renderer?.rotate(r.getString("node"), FloatArray(3) { axis.getDouble(it).toFloat() }, r.getDouble("degrees").toFloat(), animate)
        }
        requestFrame()
    }

    private fun applyTexture(done: () -> Unit) {
        val spec = texture ?: return done()
        val version = ++textureVersion
        // 拖动时会连着来很多次，排到时已经不是最新的就跳过
        background({ if (version == textureVersion) canvas.draw(spec) else null }) { bitmap ->
            if (bitmap != null) { renderer?.setTexture(spec.getString("material"), bitmap); requestFrame() }
            done()
        }
    }

    private fun <T> background(work: () -> T, done: (T) -> Unit) {
        if (destroyed) return
        worker.execute {
            val result = runCatching(work)
            main.post { if (!destroyed) result.onSuccess(done).onFailure { fail(it.toString()) } }
        }
    }

    /** 绝对路径从本地读，其余从安装包读 */
    private fun open(path: String): InputStream = if (path.startsWith("/")) File(path).inputStream() else context.assets.open(path)

    private fun read(path: String): ByteBuffer {
        val bytes = open(path).use { it.readBytes() }
        return ByteBuffer.allocateDirect(bytes.size).put(bytes).apply { flip() }
    }

    // ---- 出帧：只在有变化时画 ----

    private fun requestFrame() {
        if (frameQueued || destroyed || renderer?.hasSurface != true) return
        frameQueued = true
        Choreographer.getInstance().postFrameCallback(frame)
    }

    private fun onFrame(now: Long) {
        frameQueued = false
        val target = renderer ?: return
        // 停了一会儿再动时按一帧算，不会一下跳到终点
        val dt = ((now - lastFrame) / 1e9f).coerceIn(0f, 0.05f)
        lastFrame = now
        val loading = !target.modelReady()
        if (!loading && !ready) onModelReady()
        val turning = target.step(dt)
        val gliding = orbit.step(dt)
        target.look(orbit)
        target.render(now)
        setMoving(turning || gliding || touching)
        if (loading || turning || gliding || picking > 0) requestFrame()
    }

    private fun setMoving(value: Boolean) {
        if (value && !moving) {
            moving = true
            emit("onAnchors", mapOf("moving" to true))
        } else if (!value) {
            moving = false
            emitAnchors()
        }
    }

    private fun emitAnchors() {
        val target = renderer?.takeIf { ready && it.hasSurface } ?: return
        if (moving || anchors.isEmpty()) return
        target.look(orbit)
        val items = anchors.map { a ->
            val at = target.project(a.point)
            mapOf(
                "id" to a.id,
                "x" to kuiklyRenderContext.toDpF(at?.get(0) ?: 0f),
                "y" to kuiklyRenderContext.toDpF(at?.get(1) ?: 0f),
                "visible" to (at != null && orbit.faces(a.point)),
            )
        }
        emit("onAnchors", mapOf("moving" to false, "items" to items))
    }

    private fun pick(x: Float, y: Float, done: (String) -> Unit) {
        val target = renderer?.takeIf { ready && it.hasSurface } ?: return done("")
        picking++
        target.pick(x, y) { picking--; done(it) }
        requestFrame()
    }

    // ---- 手势 ----

    private var touching = false

    private val scaler = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            touching = true
            orbit.zoom(detector.scaleFactor)
            requestFrame()
            return true
        }
    })

    private val gestures = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true

        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, distanceX: Float, distanceY: Float): Boolean {
            if (e2.pointerCount > 1) return false
            touching = true
            orbit.drag(-kuiklyRenderContext.toDpF(distanceX), -kuiklyRenderContext.toDpF(distanceY))
            requestFrame()
            return true
        }

        override fun onFling(e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
            if (animate) orbit.fling(kuiklyRenderContext.toDpF(velocityX), kuiklyRenderContext.toDpF(velocityY))
            return true
        }

        override fun onSingleTapUp(e: MotionEvent): Boolean {
            pick(e.x, e.y) { emit("onTap", mapOf("node" to it)) }
            return true
        }
    })

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            orbit.stop()
            // 不让外层的列表把转动抢走
            parent?.requestDisallowInterceptTouchEvent(true)
        }
        scaler.onTouchEvent(event)
        if (!scaler.isInProgress) gestures.onTouchEvent(event)
        if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
            touching = false
            requestFrame()
        }
        return true
    }

    companion object {
        const val VIEW_NAME = "KRScene3DView"

        /** 只有单测会换成假的 */
        @VisibleForTesting
        internal var createRenderer: (TextureView, () -> Unit) -> SceneRenderer = ::Scene3DRenderer
    }
}
