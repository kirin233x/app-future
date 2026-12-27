package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import com.carai.app.core.i18n.i18n
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.icons.IconData
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.theme.AppMotion
import com.carai.app.uikit.util.a11y
import com.carai.app.uikit.util.throttleClick
import com.tencent.kuikly.compose.animation.core.animateFloatAsState
import com.tencent.kuikly.compose.animation.core.tween
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.heightIn
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.graphics.graphicsLayer
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.text.style.TextOverflow
import com.tencent.kuikly.compose.ui.unit.dp

/**
 * 列表 / 分组的小标题：左侧灰色小字，右侧可选「文字 + 箭头」操作。比 [SectionHeader] 轻，用在卡片外或列表组之间。
 * @param expanded 不为 null 时右侧显示可旋转的箭头（折叠组）
 * ```
 * SubHeader("最近使用", action = "清空") { clear() }
 * ```
 */
@Composable
fun SubHeader(title: String, modifier: Modifier = Modifier, icon: IconData? = null, action: String? = null, expanded: Boolean? = null, onAction: () -> Unit = {}) {
    Row(modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) AppIcon(icon, Modifier.padding(end = AppDimens.space2), size = AppDimens.iconS, tint = AppColors.textSecondary)
        Text(title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontSize = AppFonts.caption, color = AppColors.textSecondary, fontWeight = FontWeight.Medium))
        if (action != null || expanded != null) {
            // 只有箭头时用标题当名称
            val state = if (expanded == null) null else if (expanded) i18n("ui_expanded") else i18n("ui_collapsed")
            Row(Modifier.height(40.dp).a11y(if (action == null) title else null, state = state).throttleClick(intervalMs = 250, onClick = onAction).padding(start = AppDimens.space3), verticalAlignment = Alignment.CenterVertically) {
                if (action != null) Text(action, style = TextStyle(fontSize = AppFonts.caption, color = AppColors.brand))
                if (expanded != null) {
                    val turn = animateFloatAsState(if (expanded) 180f else 0f, tween(AppMotion.NORMAL, easing = AppMotion.standard))
                    AppIcon(AppIcons.ARROW_DOWN, Modifier.padding(start = AppDimens.space1).graphicsLayer { rotationZ = turn.value }, size = AppDimens.iconS, tint = AppColors.textSecondary)
                }
            }
        }
    }
}
