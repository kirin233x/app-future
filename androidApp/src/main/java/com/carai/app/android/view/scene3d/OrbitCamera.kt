package com.carai.app.android.view.scene3d

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan
import org.json.JSONObject

/** 绕着目标点转的镜头：拖动、缩放、松手后的惯性、自动转到指定角度。角度的含义见 docs/modules/scene3d.md，三端一致 */
internal class OrbitCamera {
    private var center = floatArrayOf(0f, 0f, 0f)
    /** 模型挪开了多少米。镜头反着平移，模型和背景都不用动 */
    private var shift = FloatArray(3)
    private var move: Move? = null
    /** 镜头看向的点 */
    val target: FloatArray get() = FloatArray(3) { center[it] - shift[it] }
    var yaw = 35f; private set
    var pitch = 12f; private set
    var distance = 7f; private set
    private var minDistance = 4f
    private var maxDistance = 10f
    private var spinYaw = 0f
    private var spinPitch = 0f
    private var goal: FloatArray? = null

    fun set(json: JSONObject, animate: Boolean) {
        json.optJSONArray("target")?.let { a -> center = FloatArray(3) { a.getDouble(it).toFloat() } }
        minDistance = json.optDouble("minDistance", 4.0).toFloat()
        maxDistance = json.optDouble("maxDistance", 10.0).toFloat()
        val yaw = json.optDouble("yaw", 35.0).toFloat()
        val pitch = json.optDouble("pitch", 12.0).toFloat().coerceIn(MIN_PITCH, MAX_PITCH)
        val distance = json.optDouble("distance", 7.0).toFloat().coerceIn(minDistance, maxDistance)
        stop()
        if (animate) {
            // 走近的那一边，不绕远路
            val turn = ((yaw - this.yaw) % 360 + 540) % 360 - 180
            goal = floatArrayOf(this.yaw + turn, pitch, distance)
        } else {
            this.yaw = yaw
            this.pitch = pitch
            this.distance = distance
        }
    }

    /** 模型移到别处，见共享层 SceneMove。[animate] = false 时直接到位 */
    fun move(json: JSONObject, animate: Boolean) {
        fun point(key: String) = json.optJSONArray(key)?.let { a -> FloatArray(3) { a.getDouble(it).toFloat() } }
        val to = point("to") ?: FloatArray(3)
        val seconds = json.optDouble("seconds", 0.0).toFloat()
        point("from")?.let { shift = it }
        move = if (animate && seconds > 0) Move(shift, to, seconds, json.optBoolean("speedUp")) else null
        if (move == null) shift = to
    }

    private class Move(val from: FloatArray, val to: FloatArray, val seconds: Float, val speedUp: Boolean) {
        private var time = 0f
        val done get() = time >= seconds
        fun next(dt: Float): FloatArray {
            time += dt
            val t = (time / seconds).coerceAtMost(1f)
            val k = if (speedUp) t * t * t else 1 - (1 - t) * (1 - t) * (1 - t)
            return FloatArray(3) { from[it] + (to[it] - from[it]) * k }
        }
    }

    /** 手指移动了多少 dp */
    fun drag(dx: Float, dy: Float) {
        goal = null
        yaw -= dx * DEGREES_PER_DP
        pitch = (pitch + dy * DEGREES_PER_DP).coerceIn(MIN_PITCH, MAX_PITCH)
    }

    /** 松手时的速度，dp / 秒 */
    fun fling(vx: Float, vy: Float) {
        spinYaw = -vx * DEGREES_PER_DP
        spinPitch = vy * DEGREES_PER_DP
    }

    fun zoom(factor: Float) {
        goal = null
        distance = (distance / factor).coerceIn(minDistance, maxDistance)
    }

    fun stop() {
        spinYaw = 0f
        spinPitch = 0f
        goal = null
    }

    /** 前进 [dt] 秒，返回是否还在动 */
    fun step(dt: Float): Boolean {
        val travelling = move?.let { m -> shift = m.next(dt); if (m.done) move = null; true } ?: false
        return turn(dt) || travelling
    }

    private fun turn(dt: Float): Boolean {
        goal?.let { g ->
            val k = (dt * 7f).coerceAtMost(1f)
            yaw += (g[0] - yaw) * k
            pitch += (g[1] - pitch) * k
            distance += (g[2] - distance) * k
            if (abs(g[0] - yaw) < 0.05f && abs(g[1] - pitch) < 0.05f && abs(g[2] - distance) < 0.005f) goal = null
            return goal != null
        }
        if (abs(spinYaw) < 2f && abs(spinPitch) < 2f) return false
        yaw += spinYaw * dt
        pitch = (pitch + spinPitch * dt).coerceIn(MIN_PITCH, MAX_PITCH)
        val keep = (1f - dt * 4f).coerceAtLeast(0f)
        spinYaw *= keep
        spinPitch *= keep
        return true
    }

    fun eye(): FloatArray {
        val y = yaw * RADIANS
        val p = pitch * RADIANS
        val target = target
        return floatArrayOf(target[0] + sin(y) * cos(p) * distance, target[1] + sin(p) * distance, target[2] + cos(y) * cos(p) * distance)
    }

    /** [point] 朝着镜头；背对镜头的点被车身挡着，不显示标签 */
    fun faces(point: FloatArray): Boolean {
        val eye = eye()
        val target = target
        val out = FloatArray(3) { point[it] - target[it] }
        val to = FloatArray(3) { eye[it] - point[it] }
        val length = sqrt(out.sumOf { (it * it).toDouble() } * to.sumOf { (it * it).toDouble() })
        return length == 0.0 || (0..2).sumOf { (out[it] * to[it]).toDouble() } / length > -0.15
    }

    companion object {
        private const val RADIANS = (PI / 180).toFloat()
        private const val DEGREES_PER_DP = 0.35f
        // 不能钻到地面以下，也不能翻过头顶
        private const val MIN_PITCH = 1f
        private const val MAX_PITCH = 75f
        private const val FOV = 32.0
        private const val MIN_ASPECT = 1.3

        /** 竖直视角。画面比 1.3:1 更窄时放宽，保证车头车尾都在画面里 */
        fun fov(aspect: Double): Double = 2 * atan(tan(FOV / 2 * PI / 180) * max(1.0, MIN_ASPECT / aspect)) * 180 / PI
    }
}
