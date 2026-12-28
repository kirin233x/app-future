package com.carai.app.android.view.scene3d

import android.graphics.Bitmap
import android.view.TextureView
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan
import org.json.JSONObject

/** 单测里代替 Filament：不画东西，记下收到了什么。投影按同一套镜头公式算，标签位置和真机一致 */
internal class FakeSceneRenderer(private val surface: TextureView) : SceneRenderer {
    val turned = HashMap<String, Float>()
    val textures = ArrayList<Bitmap>()
    var backdrop = ""
    var environments = 0
    var frames = 0
    var destroyed = false
    /** 点中的节点 */
    var hit = ""
    private var loaded = false
    var orbit = OrbitCamera()
        private set
    private var animating = 0f

    override val hasSurface get() = surface.width > 0
    override fun loadModel(glb: ByteBuffer): Boolean { loaded = glb.remaining() > 0; return loaded }
    override fun modelReady() = loaded
    override fun setEnvironment(ibl: ByteBuffer, skybox: ByteBuffer, info: JSONObject) { environments++ }
    override fun setBackground(value: String) { backdrop = value }
    override fun rotate(node: String, axis: FloatArray, degrees: Float, animate: Boolean) {
        if (turned.put(node, degrees) != degrees && animate) animating = 0.7f
    }
    override fun step(dt: Float): Boolean { animating -= dt; return animating > 0 }
    override fun setTexture(material: String, bitmap: Bitmap) { textures += bitmap }
    override fun look(orbit: OrbitCamera) { this.orbit = orbit }
    override fun pick(x: Float, y: Float, done: (String) -> Unit) = done(hit)
    override fun render(frameTimeNanos: Long) { frames++ }
    override fun destroy() { destroyed = true }

    override fun project(point: FloatArray): FloatArray? {
        val eye = orbit.eye()
        val y = orbit.yaw * PI / 180
        val p = orbit.pitch * PI / 180
        val (dx, dy, dz) = List(3) { (point[it] - eye[it]).toDouble() }
        val flat = dx * sin(y) + dz * cos(y)
        val depth = -(flat * cos(p) + dy * sin(p))
        if (depth <= 0) return null
        val aspect = surface.width.toDouble() / surface.height
        val half = tan(OrbitCamera.fov(aspect) * PI / 360) * depth
        val right = (dx * cos(y) - dz * sin(y)) / (half * aspect)
        val up = (dy * cos(p) - flat * sin(p)) / half
        return floatArrayOf(((right * 0.5 + 0.5) * surface.width).toFloat(), ((0.5 - up * 0.5) * surface.height).toFloat())
    }
}
