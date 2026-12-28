package com.carai.app.uikit.components.media

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import com.carai.app.core.json.AppJson
import com.carai.app.core.scene3d.SceneAnchor
import com.carai.app.core.scene3d.SceneCamera
import com.carai.app.core.scene3d.SceneRotation
import com.carai.app.core.scene3d.SceneStyle
import com.carai.app.core.scene3d.SceneTexture
import com.carai.app.uikit.theme.AppMotion
import com.tencent.kuikly.compose.extension.MakeKuiklyComposeNode
import com.tencent.kuikly.compose.ui.Modifier
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.encodeToString

/** 标签点在视图里的位置（dp，左上角为原点）。[visible] 为假表示在镜头后面或被模型自己挡住 */
@Immutable
data class AnchorPoint(val x: Float, val y: Float, val visible: Boolean)

/** 3D 视图的状态，由 [rememberScene3DState] 创建 */
@Stable
class Scene3DState {
    /** 模型自带的 model.json 原文；加载完成前为 null */
    var manifest by mutableStateOf<String?>(null)
        internal set
    /** 打不开的原因（设备不支持、文件损坏），给日志用，不直接显示给用户 */
    var error by mutableStateOf<String?>(null)
        internal set
    /** 正在转动或播放动画。标签这时淡出，停下再显示，免得跟不上 */
    var moving by mutableStateOf(false)
        internal set
    var anchors by mutableStateOf<Map<String, AnchorPoint>>(emptyMap())
        internal set
    internal var view: Scene3DNativeView? = null

    /** 视图里 ([x], [y])（dp）处是模型的哪个节点，空白处为空串。拖图片松手时用 */
    suspend fun pick(x: Float, y: Float): String {
        val target = view ?: return ""
        return suspendCancellableCoroutine { done ->
            target.pick(x, y) { if (done.isActive) done.resume(it?.optString("node").orEmpty()) }
        }
    }
}

@Composable
fun rememberScene3DState(): Scene3DState = remember { Scene3DState() }

/**
 * 3D 模型。单指转动、双指缩放由原生处理；没有东西在动时不出帧，不耗电。
 * ```
 * val scene = rememberScene3DState()
 * Scene3D("scene3d/demo_car", SceneStyle("scene3d/env/studio"), Modifier.fillMaxSize(), scene, onTap = { node -> .. })
 * if (scene.error != null) 显示备用图片
 * ```
 * 改 [rotations]、[texture]、[style] 就会更新画面，开合自带过渡动画。
 * @param model 模型目录：安装包里的（`scene3d/xxx`），或下载到本地的绝对路径；里面是 model.glb 和 model.json
 * @param camera 初始镜头；值变了会转过去，用户拖动后以用户的为准
 * @param anchors 要放标签的点，位置从 [Scene3DState.anchors] 读
 * @param onTap 点中的节点名，空白处为空串
 * @param modifier 必须有明确的宽高
 */
@Composable
fun Scene3D(
    model: String,
    style: SceneStyle,
    modifier: Modifier = Modifier,
    state: Scene3DState = rememberScene3DState(),
    camera: SceneCamera = SceneCamera(),
    rotations: List<SceneRotation> = emptyList(),
    texture: SceneTexture? = null,
    anchors: List<SceneAnchor> = emptyList(),
    onTap: (node: String) -> Unit = {},
) {
    val tap by rememberUpdatedState(onTap)
    val animate = !AppMotion.reduced
    val styleJson = remember(style) { AppJson.encodeToString(style) }
    val cameraJson = remember(camera) { AppJson.encodeToString(camera) }
    val rotationsJson = remember(rotations) { AppJson.encodeToString(rotations) }
    val textureJson = remember(texture) { texture?.let { AppJson.encodeToString(it) } }
    val anchorsJson = remember(anchors) { AppJson.encodeToString(anchors) }
    DisposableEffect(state) { onDispose { state.view = null } }
    key(model) {
        MakeKuiklyComposeNode<Scene3DNativeView>(
            { Scene3DNativeView() },
            modifier,
            viewInit = {
                state.view = this
                state.manifest = null
                state.error = null
                getViewEvent().run {
                    on("onReady") { state.manifest = it.optString("manifest") }
                    on("onError") { state.error = it.optString("message") }
                    on("onTap") { tap(it.optString("node")) }
                    on("onAnchors") { event ->
                        state.moving = event.optBoolean("moving")
                        val items = event.optJSONArray("items") ?: return@on
                        state.anchors = (0 until items.length()).mapNotNull(items::optJSONObject).associate {
                            it.optString("id") to AnchorPoint(it.optDouble("x").toFloat(), it.optDouble("y").toFloat(), it.optBoolean("visible"))
                        }
                    }
                }
            },
            viewUpdate = { v ->
                v.getViewAttr().run {
                    animate(animate)
                    set("model", model)
                    set("scene", styleJson)
                    set("camera", cameraJson)
                    set("rotations", rotationsJson)
                    set("anchors", anchorsJson)
                    if (textureJson != null) set("texture", textureJson)
                }
            },
        )
    }
}
