package com.carai.app.ui.genui.render

import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.compose.ui.unit.sp

/**
 * 设计规范：组件长什么样由这里固定，模型只决定放什么、怎么排。
 */
object Tokens {
    val pageBg = Color(0xFFF3F5F9)
    val cardBg = Color.White
    val subtleBg = Color(0xFFF6F7FA)
    val divider = Color(0xFFEDEFF3)

    val textPrimary = Color(0xFF1A1D23)
    val textBody = Color(0xFF3A3F47)
    val textSecondary = Color(0xFF8A8F99)

    val brand = Color(0xFF2F6BFF)
    val brandSoft = Color(0xFFEAF0FF)

    val normal = Color(0xFF1FA35C)
    val normalSoft = Color(0xFFE7F6EE)
    val warning = Color(0xFFE08600)
    val warningSoft = Color(0xFFFFF3DF)
    val danger = Color(0xFFE5484D)
    val dangerSoft = Color(0xFFFDECEC)

    val userBubble = Color(0xFF2F6BFF)

    val radiusCard = 16.dp
    val radiusBlock = 12.dp
    val radiusSmall = 8.dp
    val gap = 10.dp

    val titleSize = 17.sp
    val bodySize = 15.sp
    val captionSize = 13.sp
    val metricSize = 24.sp

    fun levelColor(level: String?) = when (level) {
        "warning" -> warning
        "danger" -> danger
        else -> normal
    }

    fun levelSoft(level: String?) = when (level) {
        "warning" -> warningSoft
        "danger" -> dangerSoft
        else -> normalSoft
    }
}
