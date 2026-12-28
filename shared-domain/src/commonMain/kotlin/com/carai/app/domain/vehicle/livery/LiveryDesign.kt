package com.carai.app.domain.vehicle.livery

import com.carai.app.core.scene3d.SceneLayer
import com.carai.app.core.scene3d.SceneTexture
import kotlinx.serialization.Serializable

/** 贴在某个面上的一张图。[x] [y] 是图片中心在这个面上的位置（0–1），[scale] 1 = 刚好盖满这个面，[rotation] 顺时针度数 */
@Serializable
data class LiveryLayer(
    val id: Int,
    val panel: String,
    val image: String,
    val x: Float = 0.5f,
    val y: Float = 0.5f,
    val scale: Float = 1f,
    val rotation: Float = 0f,
)

/**
 * 一套涂装：底色加若干张图，后加的盖在上面。只存图片和位置，不存合成结果，换车型、换分辨率都能重新生成。
 * 每次修改返回新对象，撤销就是用回上一个。
 */
@Serializable
data class LiveryDesign(val color: String, val layers: List<LiveryLayer> = emptyList()) {
    val isFull: Boolean get() = layers.size >= MAX_LAYERS

    /** 加一张图，放在最上面；满了原样返回 */
    fun add(panel: String, image: String, scale: Float = 1f): LiveryDesign =
        if (isFull) this else copy(layers = layers + LiveryLayer((layers.maxOfOrNull { it.id } ?: 0) + 1, panel, image, scale = scale))

    /** 改某一张图的位置、大小、角度，超出范围的值收回到允许的范围内 */
    fun edit(id: Int, change: (LiveryLayer) -> LiveryLayer): LiveryDesign = copy(
        layers = layers.map { old ->
            if (old.id != id) return@map old
            val new = change(old)
            new.copy(
                id = old.id,
                x = new.x.coerceIn(0f, 1f),
                y = new.y.coerceIn(0f, 1f),
                scale = new.scale.coerceIn(MIN_SCALE, MAX_SCALE),
                rotation = ((new.rotation % 360) + 360) % 360,
            )
        },
    )

    fun remove(id: Int): LiveryDesign = copy(layers = layers.filter { it.id != id })

    /** 交给 3D 视图的贴图描述。车模没有的面跳过：同一套涂装可以用在不同车型上 */
    fun toTexture(model: CarModel): SceneTexture = SceneTexture(
        material = model.paint.material,
        size = model.paint.textureSize,
        color = color,
        layers = layers.flatMap { layer ->
            val panel = model.panel(layer.panel) ?: return@flatMap emptyList()
            panel.parts.map { part ->
                SceneLayer(
                    image = layer.image,
                    area = listOf(panel.rect[0] + part.shift[0], panel.rect[1] + part.shift[1], panel.rect[2], panel.rect[3]),
                    clip = part.clip,
                    x = layer.x,
                    y = layer.y,
                    scale = layer.scale,
                    rotation = layer.rotation,
                )
            }
        },
    )

    companion object {
        /** 每张图都要解码进内存，太多会让低端机变慢 */
        const val MAX_LAYERS = 12
        const val MIN_SCALE = 0.1f
        const val MAX_SCALE = 4f
    }
}
