package com.carai.app.ui.genui.render

import androidx.compose.runtime.Composable
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.unit.TextUnit
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.compose.ui.unit.sp

/**
 * 设计规范：组件长什么样由这里固定，模型只决定放什么、怎么排。颜色和字号跟随 App 主题。
 */
object Tokens {
    val pageBg: Color @Composable get() = AppColors.pageBg
    val cardBg: Color @Composable get() = AppColors.cardBg
    val subtleBg: Color @Composable get() = AppColors.subtleBg
    val divider: Color @Composable get() = AppColors.divider

    val textPrimary: Color @Composable get() = AppColors.textPrimary
    val textBody: Color @Composable get() = AppColors.textPrimary
    val textSecondary: Color @Composable get() = AppColors.textSecondary

    val brand: Color @Composable get() = AppColors.brand
    val brandSoft: Color @Composable get() = AppColors.brandSoft

    val normal: Color @Composable get() = AppColors.success
    val normalSoft: Color @Composable get() = AppColors.success.copy(alpha = 0.12f)
    val warning: Color @Composable get() = AppColors.warning
    val warningSoft: Color @Composable get() = AppColors.warning.copy(alpha = 0.12f)
    val danger: Color @Composable get() = AppColors.danger
    val dangerSoft: Color @Composable get() = AppColors.danger.copy(alpha = 0.12f)

    val userBubble: Color @Composable get() = AppColors.brand

    val radiusCard = AppDimens.radiusCard
    val radiusBlock = 12.dp
    val radiusSmall = 8.dp
    val gap = 10.dp

    val titleSize: TextUnit @Composable get() = AppFonts.title
    val bodySize: TextUnit @Composable get() = AppFonts.body
    val captionSize: TextUnit @Composable get() = AppFonts.caption
    val metricSize: TextUnit @Composable get() = 24.sp * AppFonts.scale

    @Composable
    fun levelColor(level: String?) = when (level) {
        "warning" -> warning
        "danger" -> danger
        else -> normal
    }

    @Composable
    fun levelSoft(level: String?) = when (level) {
        "warning" -> warningSoft
        "danger" -> dangerSoft
        else -> normalSoft
    }
}
