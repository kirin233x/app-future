package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.carai.app.core.i18n.i18n
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.icons.IconData
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.a11y
import com.carai.app.uikit.util.throttleClick
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxHeight
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.layout.widthIn
import com.tencent.kuikly.compose.foundation.lazy.LazyListState
import com.tencent.kuikly.compose.foundation.shape.CircleShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.graphics.graphicsLayer
import com.tencent.kuikly.compose.ui.layout.Layout
import com.tencent.kuikly.compose.ui.platform.LocalDensity
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.text.style.TextOverflow
import com.tencent.kuikly.compose.ui.unit.Constraints
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.dp

/** 顶栏右侧的一个操作：有 [icon] 显示图标，否则显示文字 [label] */
class TopBarAction(
    val label: String,
    val icon: IconData? = null,
    val badge: String? = null,
    val enabled: Boolean = true,
    val onClick: () -> Unit,
)

/**
 * 顶部导航栏：自动避让状态栏，标题居中且不会压到两侧操作。
 * ```
 * AppTopBar("订单", topInset, actions = listOf(TopBarAction("搜索", AppIcons.SEARCH) { … }))
 * ```
 * @param subtitle 第二行小字（车牌、在线状态）
 * @param actions 右侧操作，最多三个；更复杂的内容用 [right]
 * @param left 左侧换成别的内容（主页的头像），不再显示返回按钮
 * @param onBack 默认关闭当前页；有未保存内容时传入自己的处理
 */
@Composable
fun AppTopBar(
    title: String,
    topInset: Float,
    showBack: Boolean = true,
    subtitle: String? = null,
    actions: List<TopBarAction> = emptyList(),
    onBack: () -> Unit = { Router.back() },
    containerColor: Color = AppColors.cardBg,
    left: (@Composable () -> Unit)? = null,
    right: (@Composable () -> Unit)? = null,
) {
    TopBarLayout(
        Modifier.background(containerColor).padding(top = topInset.dp),
        left = { if (left != null) left() else if (showBack) TopBarButton(AppIcons.BACK, i18n("ui_back"), onClick = onBack) },
        center = { TopBarTitle(title, subtitle) },
        right = {
            actions.forEach { TopBarActionView(it, AppColors.textPrimary) }
            if (right != null) Box(Modifier.padding(horizontal = AppDimens.space2)) { right() }
        },
    )
}

/**
 * 随滚动渐显的顶栏，叠在列表上方使用。[progress] 0 = 完全透明（页面顶部），1 = 实底 + 标题。
 * - 大标题页：列表第一项放 [LargeTitle]，滚上去后小标题在顶栏淡入
 * - 沉浸头图页：[onMedia] = true，透明时按钮为白色 + 半透明圆底
 * ```
 * Box {
 *     LazyColumn(state = list) { item { LargeTitle("消息", topInset) }; … }
 *     ScrollTopBar("消息", topInset, rememberScrollProgress(list, 44.dp))
 * }
 * ```
 */
@Composable
fun ScrollTopBar(
    title: String,
    topInset: Float,
    progress: () -> Float,
    showBack: Boolean = true,
    onMedia: Boolean = false,
    actions: List<TopBarAction> = emptyList(),
    onBack: () -> Unit = { Router.back() },
) {
    val bg = AppColors.cardBg
    Box(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(AppDimens.topBarHeight + topInset.dp).graphicsLayer { alpha = progress() }.background(bg), contentAlignment = Alignment.BottomCenter) { AppDivider() }
        TopBarLayout(
            Modifier.padding(top = topInset.dp),
            left = { if (showBack) FadingButton(progress, onMedia, AppIcons.BACK, i18n("ui_back"), onClick = onBack) },
            center = { Box(Modifier.graphicsLayer { alpha = ((progress() - 0.4f) / 0.6f).coerceIn(0f, 1f) }) { TopBarTitle(title, null) } },
            right = { actions.forEach { a -> if (a.icon != null) FadingButton(progress, onMedia, a.icon, a.label, a.badge, a.enabled, a.onClick) else TopBarActionView(a, AppColors.textPrimary) } },
        )
    }
}

/** 大标题：列表的第一项，配合 [ScrollTopBar]。已包含顶栏高度的留白 */
@Composable
fun LargeTitle(title: String, topInset: Float, modifier: Modifier = Modifier, subtitle: String? = null) {
    Column(modifier.fillMaxWidth().padding(top = topInset.dp + AppDimens.topBarHeight + AppDimens.space1, bottom = AppDimens.space3)) {
        Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontSize = AppFonts.title * 1.55f, color = AppColors.textPrimary, fontWeight = FontWeight.Bold))
        if (subtitle != null) Text(subtitle, Modifier.padding(top = AppDimens.space1), style = TextStyle(fontSize = AppFonts.caption, color = AppColors.textSecondary))
    }
}

/** 列表从顶部滚过 [distance] 的进度 0..1，给 [ScrollTopBar] 用。返回函数：在绘制阶段读取，滚动时不重组 */
@Composable
fun rememberScrollProgress(list: LazyListState, distance: Dp = 48.dp): () -> Float {
    val px = with(LocalDensity.current) { distance.toPx() }
    return remember(list, px) { { if (list.firstVisibleItemIndex > 0) 1f else (list.firstVisibleItemScrollOffset / px).coerceIn(0f, 1f) } }
}

/** 编辑页标题栏：左取消、右完成，标题靠左。[confirmEnabled] = false 时完成按钮置灰 */
@Composable
fun EditTopBar(title: String, topInset: Float, onCancel: () -> Unit, confirmEnabled: Boolean = true, subtitle: String? = null, onConfirm: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(AppColors.cardBg).padding(top = topInset.dp).height(AppDimens.topBarHeight + AppDimens.space2).padding(horizontal = AppDimens.space2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoundAction(AppIcons.CLOSE, i18n("ui_cancel"), AppColors.subtleBg, AppColors.textPrimary, onClick = onCancel)
        Column(Modifier.weight(1f).padding(horizontal = AppDimens.space2)) {
            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontSize = AppFonts.title, color = AppColors.textPrimary, fontWeight = FontWeight.Bold))
            if (subtitle != null) Text(subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontSize = AppFonts.tiny, color = AppColors.textSecondary))
        }
        RoundAction(AppIcons.CHECK, i18n("ui_done"), if (confirmEnabled) AppColors.brand else AppColors.subtleBg, if (confirmEnabled) AppColors.textOnBrand else AppColors.disabled, confirmEnabled, onConfirm)
    }
}

@Composable
private fun RoundAction(icon: IconData, label: String, bg: Color, tint: Color, enabled: Boolean = true, onClick: () -> Unit) {
    Box(Modifier.size(AppDimens.touchTarget).a11y(label).throttleClick(enabled = enabled, onClick = onClick), contentAlignment = Alignment.Center) {
        Box(Modifier.size(36.dp).background(bg, CircleShape), contentAlignment = Alignment.Center) { AppIcon(icon, size = AppDimens.iconM, tint = tint) }
    }
}

@Composable
private fun TopBarTitle(title: String, subtitle: String?) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontSize = AppFonts.subtitle, color = AppColors.textPrimary, fontWeight = FontWeight.Bold))
        if (!subtitle.isNullOrEmpty()) Text(subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontSize = AppFonts.tiny, color = AppColors.textSecondary))
    }
}

/** 顶栏图标按钮：点击区 44dp */
@Composable
private fun TopBarButton(icon: IconData, label: String, tint: Color = AppColors.textPrimary, badge: String? = null, enabled: Boolean = true, onClick: () -> Unit) {
    Box(Modifier.size(AppDimens.touchTarget).a11y(label).throttleClick(enabled = enabled, onClick = onClick), contentAlignment = Alignment.Center) {
        Box {
            AppIcon(icon, size = AppDimens.iconL, tint = if (enabled) tint else AppColors.disabled)
            badge?.let { TabBadge(it) }
        }
    }
}

@Composable
private fun TopBarActionView(a: TopBarAction, tint: Color) {
    if (a.icon != null) TopBarButton(a.icon, a.label, tint, a.badge, a.enabled, a.onClick)
    else Box(
        Modifier.height(AppDimens.touchTarget).widthIn(min = AppDimens.touchTarget).throttleClick(enabled = a.enabled, onClick = a.onClick).padding(horizontal = AppDimens.space2),
        contentAlignment = Alignment.Center,
    ) { Text(a.label, maxLines = 1, style = TextStyle(fontSize = AppFonts.body, color = if (a.enabled) AppColors.brand else AppColors.disabled, fontWeight = FontWeight.Medium)) }
}

/** 头图上的按钮：两套样式叠放，按进度交叉淡化 */
@Composable
private fun FadingButton(progress: () -> Float, onMedia: Boolean, icon: IconData, label: String, badge: String? = null, enabled: Boolean = true, onClick: () -> Unit) {
    if (!onMedia) { TopBarButton(icon, label, badge = badge, enabled = enabled, onClick = onClick); return }
    Box(Modifier.size(AppDimens.touchTarget).a11y(label).throttleClick(enabled = enabled, onClick = onClick), contentAlignment = Alignment.Center) {
        Box(Modifier.size(34.dp).graphicsLayer { alpha = 1f - progress() }.background(Color(0x52000000), CircleShape), contentAlignment = Alignment.Center) {
            AppIcon(icon, size = AppDimens.iconM, tint = Color.White)
        }
        // 透明度放在外层：直接加在图标上，滑动时每帧都会重画矢量路径
        Box(Modifier.graphicsLayer { alpha = progress() }) { AppIcon(icon, size = AppDimens.iconL) }
        badge?.let { Box(Modifier.size(AppDimens.iconL)) { TabBadge(it) } }
    }
}

/** 标题按整条宽度居中；放不下时让位给两侧并省略，不会压在按钮上 */
@Composable
private fun TopBarLayout(modifier: Modifier, left: @Composable () -> Unit, center: @Composable () -> Unit, right: @Composable () -> Unit) {
    Layout(
        content = {
            Row(Modifier.fillMaxHeight(), verticalAlignment = Alignment.CenterVertically) { left() }
            Row(Modifier.fillMaxHeight(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.End) { right() }
            Box(contentAlignment = Alignment.Center) { center() }
        },
        modifier = modifier.fillMaxWidth().height(AppDimens.topBarHeight).padding(horizontal = AppDimens.space1),
    ) { m, c ->
        val h = c.maxHeight
        val side = Constraints(maxWidth = c.maxWidth / 2, minHeight = h, maxHeight = h)
        val l = m[0].measure(side)
        val r = m[1].measure(side)
        val gap = AppDimens.space2.roundToPx()
        val t = m[2].measure(Constraints(maxWidth = (c.maxWidth - l.width - r.width - 2 * gap).coerceAtLeast(0), maxHeight = h))
        val centered = (c.maxWidth - t.width) / 2
        val min = l.width + gap
        val max = (c.maxWidth - r.width - gap - t.width).coerceAtLeast(min)
        layout(c.maxWidth, h) {
            l.place(0, 0)
            r.place(c.maxWidth - r.width, 0)
            t.place(centered.coerceIn(min, max), (h - t.height) / 2)
        }
    }
}
