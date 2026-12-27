package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.i18n
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.theme.AppMotion
import com.carai.app.uikit.util.a11y
import com.carai.app.uikit.util.plainClick
import com.carai.app.uikit.util.tapToFocus
import com.tencent.kuikly.compose.animation.animateColorAsState
import com.tencent.kuikly.compose.animation.core.animateFloatAsState
import com.tencent.kuikly.compose.animation.core.tween
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.BoxScope
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxHeight
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.alpha
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.draw.clipToBounds
import com.tencent.kuikly.compose.ui.graphics.graphicsLayer
import com.tencent.kuikly.compose.ui.layout.layout
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.text.style.TextOverflow
import com.tencent.kuikly.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * [FilterBar] 的一个下拉条件。
 * @param multiSelect false：单选列表，点一下就生效并收起，[options] 第 0 项约定为「不限 / 综合」；true：胶囊多选，点「确定」生效
 */
@Immutable
class FilterMenu(val key: String, val title: String, val options: List<String>, val multiSelect: Boolean = false)

/**
 * 下拉筛选栏（商品 / 门店 / 充电站列表顶部）。[content] 是下面的列表，展开的面板和遮罩盖在它上面，所以 FilterBar 要包住列表。
 * ```
 * FilterBar(menus, filters, { filters = it; paginator.refresh() }, Modifier.weight(1f)) { PagingList(...) }
 * ```
 * @param selected 菜单 key → 选中的下标；没有 key 表示没选
 */
@Composable
fun FilterBar(
    menus: List<FilterMenu>,
    selected: Map<String, Set<Int>>,
    onChange: (Map<String, Set<Int>>) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    var open by remember { mutableStateOf<String?>(null) }
    // 收起动画期间面板内容不能消失
    var shown by remember { mutableStateOf<FilterMenu?>(null) }
    menus.firstOrNull { it.key == open }?.let { if (it !== shown) shown = it }
    val p by animateFloatAsState(if (open != null) 1f else 0f, tween(AppMotion.NORMAL, easing = if (open != null) AppMotion.enter else AppMotion.exit))

    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().height(AppDimens.touchTarget).background(AppColors.cardBg)) {
            menus.forEach { m -> FilterTab(m, selected[m.key].orEmpty(), open == m.key, Modifier.weight(1f)) { open = if (open == m.key) null else m.key } }
        }
        AppDivider()
        Box(Modifier.fillMaxWidth().weight(1f, fill = false).clipToBounds()) {
            content()
            val menu = shown
            if (menu != null && p > 0f) {
                Box(Modifier.matchParentSize().alpha(p).background(AppColors.mask).a11y(i18n("ui_close")).plainClick { open = null })
                Box(
                    Modifier.layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints)
                        layout(placeable.width, placeable.height) { placeable.place(0, ((p - 1f) * placeable.height).roundToInt()) }
                    }.clip(RoundedCornerShape(bottomStart = AppDimens.radiusCard, bottomEnd = AppDimens.radiusCard)).background(AppColors.cardBg).tapToFocus { },
                ) {
                    val current = selected[menu.key].orEmpty()
                    val commit: (Set<Int>) -> Unit = { s ->
                        open = null
                        if (s != current) onChange(if (s.isEmpty()) selected - menu.key else selected + (menu.key to s))
                    }
                    key(menu.key) { if (menu.multiSelect) MultiPanel(menu, current, commit) else SinglePanel(menu, current, commit) }
                }
            }
        }
    }
}

@Composable
private fun FilterTab(menu: FilterMenu, selected: Set<Int>, open: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val chosen = if (menu.multiSelect) selected.isNotEmpty() else selected.any { it > 0 }
    val color by animateColorAsState(if (open || chosen) AppColors.brand else AppColors.textBody, tween(AppMotion.FAST))
    val rotation by animateFloatAsState(if (open) 180f else 0f, tween(AppMotion.NORMAL))
    val title = when {
        !chosen -> menu.title
        menu.multiSelect -> "${menu.title} · ${selected.size}"
        else -> menu.options.getOrElse(selected.first()) { menu.title }
    }
    Row(modifier.fillMaxHeight().plainClick(onClick = onClick).padding(horizontal = AppDimens.space1), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis, style = textStyle(AppFonts.caption, color, if (open || chosen) FontWeight.Medium else FontWeight.Normal))
        AppIcon(AppIcons.ARROW_DOWN, Modifier.padding(start = 2.dp).graphicsLayer { rotationZ = rotation }, size = 12.dp, tint = color)
    }
}

@Composable
private fun SinglePanel(menu: FilterMenu, selected: Set<Int>, onCommit: (Set<Int>) -> Unit) {
    val current = selected.firstOrNull() ?: 0
    Column(Modifier.fillMaxWidth().padding(vertical = AppDimens.space1)) {
        menu.options.forEachIndexed { i, text ->
            val on = i == current
            Row(
                Modifier.fillMaxWidth().height(AppDimens.touchTarget).a11y(selected = on).plainClick { onCommit(if (i == 0) emptySet() else setOf(i)) }.padding(horizontal = AppDimens.pagePadding),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text, Modifier.weight(1f), style = textStyle(AppFonts.body, if (on) AppColors.brand else AppColors.textPrimary, if (on) FontWeight.Medium else FontWeight.Normal))
                if (on) AppIcon(AppIcons.CHECK, size = AppDimens.iconS, tint = AppColors.brand)
            }
        }
    }
}

@Composable
private fun MultiPanel(menu: FilterMenu, selected: Set<Int>, onCommit: (Set<Int>) -> Unit) {
    var draft by remember { mutableStateOf(selected) }
    Column(Modifier.fillMaxWidth().padding(AppDimens.space4), verticalArrangement = Arrangement.spacedBy(AppDimens.space5)) {
        ChipGroup(menu.options, draft, { draft = it }, multiSelect = true)
        Row(horizontalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
            AppButton(i18n("ui_reset"), Modifier.weight(1f), ButtonVariant.Secondary, ButtonSize.Medium) { draft = emptySet() }
            AppButton(if (draft.isEmpty()) i18n("ui_ok") else "${i18n("ui_ok")}（${draft.size}）", Modifier.weight(1f), size = ButtonSize.Medium) { onCommit(draft) }
        }
    }
}
