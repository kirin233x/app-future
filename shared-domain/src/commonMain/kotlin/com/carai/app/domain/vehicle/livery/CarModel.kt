package com.carai.app.domain.vehicle.livery

import com.carai.app.core.json.AppJson
import com.carai.app.core.json.decodeOrNull
import com.carai.app.core.scene3d.SceneAnchor
import com.carai.app.core.scene3d.SceneRotation
import com.carai.app.domain.vehicle.Freshness
import com.carai.app.domain.vehicle.StatusPart
import com.carai.app.domain.vehicle.VehicleStatus
import com.carai.app.domain.vehicle.freshness
import kotlinx.serialization.Serializable

/** 车模自带的清单 model.json，字段含义见 docs/guide/car-model-spec.md */
@Serializable
data class CarModel(
    val version: Int,
    val target: List<Float>,
    val paint: CarPaint,
    val parts: List<CarPart> = emptyList(),
    val panels: List<CarPanel> = emptyList(),
    val anchors: List<SceneAnchor> = emptyList(),
) {
    /** [open] 里的部件打开，其余关上 */
    fun rotations(open: Set<String>): List<SceneRotation> =
        parts.map { SceneRotation(it.node, it.axis, if (it.id in open) it.open else 0f) }

    /** 点中的节点属于哪个能涂装的面；玻璃、轮胎等返回 null */
    fun panelAt(node: String): CarPanel? = panels.firstOrNull { node in it.nodes }

    fun panel(id: String): CarPanel? = panels.firstOrNull { it.id == id }

    companion object {
        /** 能识别的最高版本；更新的模型可能有不认识的规则，按打不开处理 */
        private const val VERSION = 1

        fun parse(json: String): CarModel? =
            AppJson.decodeOrNull(serializer(), json)?.takeIf { it.version in 1..VERSION }
    }
}

@Serializable
data class CarPaint(val material: String, val textureSize: Int)

/** 能开合的部件 */
@Serializable
data class CarPart(val id: String, val node: String, val axis: List<Float>, val open: Float)

/** 能涂装的面。[rect] 是图片摆放的范围，[parts] 是实际画到贴图的哪里：整侧由侧围和车门两块拼成 */
@Serializable
data class CarPanel(val id: String, val nodes: List<String>, val rect: List<Float>, val parts: List<PanelPart>)

@Serializable
data class PanelPart(val clip: List<Float>, val shift: List<Float>)

/** 车况里开着的部件，和车模清单的部件 id 一致。不是实时的不算，免得显示早就关上的后备箱。车况没有单个车门 */
fun VehicleStatus.openParts(now: Long): Set<String> =
    if (trunkOpen && freshness(StatusPart.DOORS, now) == Freshness.LIVE) setOf("trunk") else emptySet()
