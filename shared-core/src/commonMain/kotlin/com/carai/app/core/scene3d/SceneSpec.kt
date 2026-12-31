package com.carai.app.core.scene3d

import kotlinx.serialization.Serializable

/*
 * 3D 视图的描述，三端原生视图按它画，协议见 docs/modules/scene3d.md。不含任何业务概念，也不认识具体引擎。
 */

/** 场景：[environment] 是环境目录（环境光 + 天空盒），[background] 决定车后面显示什么 */
@Serializable
data class SceneStyle(val environment: String, val background: String = SKYBOX) {
    companion object {
        /** 显示环境自带的全景背景 */
        const val SKYBOX = "skybox"
        /** 不画背景，露出后面的界面；光照不变。也可以写 #RRGGBB 用纯色 */
        const val TRANSPARENT = "transparent"
    }
}

/** 镜头绕 [target] 转。[yaw] 0 = 正对车头，90 = 车的左侧；[pitch] 俯角；[distance] 米。用户可以拖动、双指缩放。[jump] 直接到位，不转过去 */
@Serializable
data class SceneCamera(
    val target: List<Float> = listOf(0f, 0f, 0f),
    val yaw: Float = 35f,
    val pitch: Float = 12f,
    val distance: Float = 7f,
    val minDistance: Float = 4f,
    val maxDistance: Float = 10f,
    val jump: Boolean = false,
)

/**
 * 整个模型移到 [to]（米，相对原来的位置），用 [seconds] 秒，0 是直接到位；[from] 不为空时从那里开始，否则从现在的位置。
 * [speedUp] 起步慢、越来越快（开走），否则越来越慢（停下）
 */
@Serializable
data class SceneMove(val to: List<Float> = listOf(0f, 0f, 0f), val from: List<Float>? = null, val seconds: Float = 0f, val speedUp: Boolean = false)

/** 让节点 [node] 绕自己的原点转到 [degrees] 度（右手定则），0 = 模型里的初始位置 */
@Serializable
data class SceneRotation(val node: String, val axis: List<Float>, val degrees: Float)

/** 换掉 [material] 的底图：先涂满 [color]，再按顺序画 [layers]。边长 [size] 像素，是正方形 */
@Serializable
data class SceneTexture(val material: String, val size: Int, val color: String, val layers: List<SceneLayer> = emptyList())

/**
 * 贴图上的一张图片。[area]、[clip] 是 `[x, y, 宽, 高]`，占整张贴图的比例。
 * 图片等比缩放，刚好盖满 [area] 时为 1 倍；中心放在 [area] 的 ([x], [y]) 处，顺时针转 [rotation] 度，只画 [clip] 之内。
 * @param image 本地文件路径，或 data:image 开头的内容
 */
@Serializable
data class SceneLayer(
    val image: String,
    val area: List<Float>,
    val clip: List<Float>,
    val x: Float = 0.5f,
    val y: Float = 0.5f,
    val scale: Float = 1f,
    val rotation: Float = 0f,
)

/** 模型上的一个点（米），视图会告诉界面它在屏幕上的位置，用来放标签 */
@Serializable
data class SceneAnchor(val id: String, val position: List<Float>)
