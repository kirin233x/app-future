package com.carai.app.core.window

import com.carai.app.core.util.WidthClass

/**
 * 高度断点（dp）。只看宽度不够：手机横屏、iPhone Duo 合上时都很矮，顶部大图和底部 TabBar 会吃掉大半屏。
 */
enum class HeightClass(val minHeightDp: Float) {
    COMPACT(0f), MEDIUM(480f), EXPANDED(900f);

    companion object {
        fun of(heightDp: Float): HeightClass = entries.lastOrNull { heightDp >= it.minHeightDp } ?: COMPACT
    }
}

/** 铰链状态。不能折叠的设备恒为 [NONE] */
enum class HingeState { NONE, CLOSED, HALF_OPEN, OPEN }

/** 页面内的一块矩形（dp，原点是页面左上角） */
data class WindowRect(val x: Float, val y: Float, val width: Float, val height: Float) {
    val right: Float get() = x + width
    val bottom: Float get() = y + height
}

/** 设备姿态，由 [WindowInfo.posture] 推出 */
enum class Posture {
    /** 普通手机、合上，或完全展开 */
    FLAT,
    /** 半开、折痕横向：像笔记本一样立在桌上。上半屏放画面，下半屏放操作 */
    TABLETOP,
    /** 半开、折痕竖向：像书一样。左右各放一块内容，别让文字和按钮跨过折痕 */
    BOOK,
}

/** 主导航放哪里 */
enum class NavPlacement { BOTTOM, RAIL }

/**
 * 当前窗口。永远按窗口尺寸决定布局，不要判断机型：分屏、小窗、折叠、旋转都会改变它。
 *
 * 常见设备（dp）：普通手机 393×852；iPhone Duo 合上约 466×678、展开约 890×626；书本式折叠屏展开约 700×800；平板 800×1280。
 * @param crease 折痕区域；设备不报告位置时为 null
 * @param occlusions 被摄像头、侧边状态栏等挡住的区域
 */
data class WindowInfo(
    val widthDp: Float,
    val heightDp: Float,
    val hinge: HingeState = HingeState.NONE,
    val crease: WindowRect? = null,
    val occlusions: List<WindowRect> = emptyList(),
) {
    val widthClass: WidthClass get() = WidthClass.of(widthDp)
    val heightClass: HeightClass get() = HeightClass.of(heightDp)
    val isLandscape: Boolean get() = widthDp > heightDp

    /** 折痕是否竖向。拿不到位置时按形状猜：书本式设备展开后，竖着拿折痕竖向、转成横屏折痕横向 */
    private val creaseVertical: Boolean get() = crease?.let { it.height >= it.width } ?: !isLandscape

    val posture: Posture
        get() = when {
            hinge != HingeState.HALF_OPEN -> Posture.FLAT
            creaseVertical -> Posture.BOOK
            else -> Posture.TABLETOP
        }

    /** 够宽就用侧边导航；手机横屏虽窄但很矮，也用侧边，给内容留高度 */
    val navPlacement: NavPlacement
        get() = if (widthClass != WidthClass.COMPACT || (isLandscape && heightClass == HeightClass.COMPACT)) NavPlacement.RAIL else NavPlacement.BOTTOM

    /** 能不能并排放「列表 + 详情」 */
    val canSplit: Boolean get() = widthDp >= SPLIT_MIN_WIDTH

    /** 去掉左侧 / 右侧一条之后的窗口（侧边导航、分栏后的子区域），折痕坐标一起平移 */
    fun inset(left: Float = 0f, right: Float = 0f): WindowInfo {
        if (left == 0f && right == 0f) return this
        return copy(widthDp = (widthDp - left - right).coerceAtLeast(0f), crease = crease?.copy(x = crease.x - left), occlusions = occlusions.map { it.copy(x = it.x - left) })
    }

    /**
     * 左右分栏的位置：折痕竖向且落在内容中间时沿折痕分，两栏都不跨折痕；否则按 [ratio]。
     * 返回（左栏宽，间隙宽）。
     */
    fun splitAt(ratio: Float, containerWidth: Float = widthDp): Pair<Float, Float> {
        val c = crease
        val usable = c != null && creaseVertical && hinge != HingeState.CLOSED && c.x > containerWidth * 0.25f && c.right < containerWidth * 0.75f
        // 完全摊平时折痕不影响阅读，只在半开或折痕有实际宽度时让开
        return if (usable && c != null && (hinge == HingeState.HALF_OPEN || c.width > 0f)) c.x to c.width else containerWidth * ratio to 0f
    }

    /** 上下分区的位置（[Posture.TABLETOP]）：返回（上半高，折痕高） */
    fun foldAt(containerHeight: Float = heightDp): Pair<Float, Float> {
        val c = crease ?: return containerHeight / 2 to 0f
        return if (c.y > containerHeight * 0.2f && c.bottom < containerHeight * 0.8f) c.y to c.height else containerHeight / 2 to 0f
    }

    /** 内容限宽后的左右边距：窄屏用 [min]，宽屏把 [maxContent] 宽的内容居中 */
    fun sidePadding(maxContent: Float, min: Float = 16f): Float = maxOf(min, (widthDp - maxContent) / 2)

    companion object {
        const val SPLIT_MIN_WIDTH = 720f
        /** 单测、预览和拿不到窗口时的默认值 */
        val Phone = WindowInfo(393f, 852f)
    }
}
