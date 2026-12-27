package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import com.carai.app.core.i18n.i18n
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.util.a11y
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.layout.widthIn
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.layout.Layout
import com.tencent.kuikly.compose.ui.semantics.clearAndSetSemantics
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.Constraints
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.compose.ui.unit.sp

private val DotSize = 8.dp
private val BadgeHeight = 16.dp

/**
 * 角标：空串 = 小红点，其他 = 数字 / 短文字。数字先用 `Formats.badge(count)` 转成 "99+"。
 * 单独放在一行里用本组件；要贴在图标 / 头像右上角用 [BadgedBox]。
 * @param outline 描边颜色：角标压在图片或同色内容上时传背景色，让边界清楚
 * ```
 * Badge("3")
 * ```
 */
@Composable
fun Badge(text: String, modifier: Modifier = Modifier, color: Color = AppColors.danger, outline: Color? = null) {
    val shape = RoundedCornerShape(BadgeHeight)
    val frame = if (outline != null) modifier.clip(shape).background(outline).padding(1.5.dp) else modifier
    if (text.isEmpty()) {
        Box(frame.a11y(i18n("ui_new_content")).size(DotSize).clip(shape).background(color))
        return
    }
    val count = text[0].isDigit()
    Box(
        // 数字读成「3 条新提醒」，单独一个 3 听不懂；「新」这类文字原样读
        frame.a11y(if (count) i18n("ui_unread", text) else null).height(BadgeHeight).widthIn(min = BadgeHeight).clip(shape).background(color).padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, if (count) Modifier.clearAndSetSemantics { } else Modifier, color = AppColors.textOnBrand, fontSize = 10.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

/**
 * 给任意内容挂角标。角标不占布局空间；文字变长时只向右伸展，不会盖住图标主体。
 * @param badge null 不显示；"" 红点；其他显示文字
 * @param inset 角标向内收的距离：图标用默认 0，圆形头像传尺寸的 1/8 左右，让角标落在圆弧上
 * ```
 * BadgedBox(Formats.badge(unread)) { AppIcon(AppIcons.BELL, size = AppDimens.iconL) }
 * ```
 */
@Composable
fun BadgedBox(
    badge: String?,
    modifier: Modifier = Modifier,
    inset: Dp = 0.dp,
    color: Color = AppColors.danger,
    outline: Color? = null,
    content: @Composable () -> Unit,
) {
    Layout(
        content = {
            Box { content() }
            if (badge != null) Badge(badge, color = color, outline = outline)
        },
        modifier = modifier,
    ) { measurables, constraints ->
        val body = measurables[0].measure(constraints)
        val mark = measurables.getOrNull(1)?.measure(Constraints())
        layout(body.width, body.height) {
            body.place(0, 0)
            if (mark != null) {
                val dx = inset.roundToPx()
                // 红点的圆心压在内容右上角；文字角标左边缘固定，内容越长越往右
                val x = if (badge.isNullOrEmpty()) body.width - mark.width / 2 else body.width - mark.height / 2
                mark.place(x - dx, dx - mark.height / 2 + if (badge.isNullOrEmpty()) 1.dp.roundToPx() else 0)
            }
        }
    }
}
