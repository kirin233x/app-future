package com.carai.app.android.view.scene3d

import android.graphics.Bitmap
import java.nio.ByteBuffer
import org.json.JSONObject

/** [KRScene3DView] 用到的渲染能力，只在主线程调用。单测里加载不了 Filament 的 so，用假的实现代替 */
internal interface SceneRenderer {
    /** 有画布才能出帧 */
    val hasSurface: Boolean

    fun loadModel(glb: ByteBuffer): Boolean

    /** 贴图分帧解码，每帧问一次；完成后才放进场景 */
    fun modelReady(): Boolean

    fun setEnvironment(ibl: ByteBuffer, skybox: ByteBuffer, info: JSONObject)

    /** skybox / transparent / #RRGGBB，见 SceneStyle */
    fun setBackground(value: String)

    fun rotate(node: String, axis: FloatArray, degrees: Float, animate: Boolean)

    /** 推进开合动画 [dt] 秒，返回是否还在动 */
    fun step(dt: Float): Boolean

    /** [bitmap] 用完会回收 */
    fun setTexture(material: String, bitmap: Bitmap)

    fun look(orbit: OrbitCamera)

    /** 世界坐标 → 视图像素；在镜头后面返回 null */
    fun project(point: FloatArray): FloatArray?

    /** 视图像素处的节点名，空白处为空串。要再画一两帧才有结果 */
    fun pick(x: Float, y: Float, done: (String) -> Unit)

    fun render(frameTimeNanos: Long)

    fun destroy()
}
