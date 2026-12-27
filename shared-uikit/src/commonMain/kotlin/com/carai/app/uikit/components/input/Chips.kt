package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import com.carai.app.core.i18n.i18n
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.icons.IconData
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.theme.AppMotion
import com.carai.app.uikit.util.a11y
import com.carai.app.uikit.util.plainClick
import com.carai.app.uikit.util.pressable
import com.tencent.kuikly.compose.animation.animateColorAsState
import com.tencent.kuikly.compose.animation.core.tween
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.border
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.ExperimentalLayoutApi
import com.tencent.kuikly.compose.foundation.layout.FlowRow
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.shape.CircleShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.alpha
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.text.style.TextOverflow
import com.tencent.kuikly.compose.ui.unit.dp

/**
 * 可选中的胶囊（规格、筛选、话题）。给 [onClose] 时右侧带关闭按钮（已选条件、搜索历史）。
 * 只展示不可点的小标签用 [Tag]。
 */
@Composable
fun Chip(
    text: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: IconData? = null,
    onClose: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val bg by animateColorAsState(if (selected) AppColors.brandSoft else AppColors.subtleBg, tween(AppMotion.FAST))
    val fg by animateColorAsState(if (selected) AppColors.brand else AppColors.textBody, tween(AppMotion.FAST))
    val line by animateColorAsState(if (selected) AppColors.brand else Color.Transparent, tween(AppMotion.FAST))
    Row(
        modifier.a11y(selected = selected).pressable(enabled, throttleMs = 0, onClick = onClick).alpha(if (enabled) 1f else DISABLED_ALPHA)
            .height(32.dp).clip(CircleShape).background(bg).border(1.dp, line, CircleShape).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AppDimens.space1),
    ) {
        if (icon != null) AppIcon(icon, size = AppDimens.iconS, tint = fg)
        Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis, style = textStyle(AppFonts.caption, fg, if (selected) FontWeight.Medium else FontWeight.Normal))
        if (onClose != null) AppIcon(AppIcons.CLOSE, Modifier.a11y(i18n("ui_remove")).plainClick(enabled, onClick = onClose), size = 14.dp, tint = if (selected) fg else AppColors.textSecondary)
    }
}

/**
 * 胶囊组（自动换行）。[multiSelect] = false 时单选（再次点击已选项不取消）；给 [onClose] 时每项可关闭。
 * `ChipGroup(colors, selected, { selected = it }, disabled = setOf(3))`
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChipGroup(
    options: List<String>,
    selected: Set<Int>,
    onChange: (Set<Int>) -> Unit,
    modifier: Modifier = Modifier,
    multiSelect: Boolean = false,
    disabled: Set<Int> = emptySet(),
    onClose: ((Int) -> Unit)? = null,
) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(AppDimens.space2), verticalArrangement = Arrangement.spacedBy(AppDimens.space2)) {
        options.forEachIndexed { i, text ->
            Chip(text, i in selected, enabled = i !in disabled, onClose = onClose?.let { { it(i) } }) {
                onChange(
                    when {
                        !multiSelect -> setOf(i)
                        i in selected -> selected - i
                        else -> selected + i
                    },
                )
            }
        }
    }
}
