package com.carai.app.ui.theme

import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.compose.ui.unit.sp

/** 全局设计规范：颜色 / 圆角 / 间距 / 字号。页面里不要写魔法数，统一从这里取。 */
object AppColors {
    val pageBg = Color(0xFFF3F5F9)
    val cardBg = Color.White
    val subtleBg = Color(0xFFF6F7FA)
    val divider = Color(0xFFEDEFF3)

    val textPrimary = Color(0xFF1A1D23)
    val textBody = Color(0xFF3A3F47)
    val textSecondary = Color(0xFF8A8F99)
    val textOnBrand = Color.White

    val brand = Color(0xFF2F6BFF)
    val brandSoft = Color(0xFFEAF0FF)
    val disabled = Color(0xFFB8C2D6)

    val success = Color(0xFF1FA35C)
    val warning = Color(0xFFE08600)
    val danger = Color(0xFFE5484D)
}

object AppDimens {
    val radiusCard = 16.dp
    val radiusBlock = 12.dp
    val radiusSmall = 8.dp
    val pagePadding = 16.dp
    val gap = 12.dp
    val topBarHeight = 48.dp
    val buttonHeight = 46.dp
}

object AppFonts {
    val title = 18.sp
    val subtitle = 16.sp
    val body = 15.sp
    val caption = 13.sp
}
