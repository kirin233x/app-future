package com.carai.app.ui.main

import androidx.compose.runtime.Composable
import com.carai.app.core.i18n.i18n
import com.carai.app.ui.carsale.parseColor
import com.carai.app.uikit.components.Text
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.motion.Reveal
import com.carai.app.uikit.motion.RevealFrom
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.OnPicture
import com.carai.app.uikit.util.a11y
import com.carai.app.uikit.util.plainClick
import com.carai.app.uikit.util.pressable
import com.tencent.kuikly.compose.BackHandler
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.PaddingValues
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.heightIn
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.foundation.layout.widthIn
import com.tencent.kuikly.compose.foundation.lazy.LazyRow
import com.tencent.kuikly.compose.foundation.lazy.items
import com.tencent.kuikly.compose.foundation.shape.CircleShape
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.graphics.Brush
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.text.style.TextAlign
import com.tencent.kuikly.compose.ui.text.style.TextOverflow
import com.tencent.kuikly.compose.ui.unit.dp

/** 「我的座驾 粤B12345 ⌄」：正在看的是哪个，点一下展开横划卡。只有一个时不能点；[urgent] 表示别的卡上有事要办 */
@Composable
internal fun SlotName(slot: HomeSlot, expandable: Boolean, expanded: Boolean, urgent: Boolean, onClick: () -> Unit) {
    val label = "${slot.title} ${slot.hint}"
    val state = if (expanded) i18n("car_home_expanded") else i18n("car_home_collapsed")
    val click = if (expandable) Modifier.a11y(if (urgent) i18n("car_home_has_todo", label) else label, state = state).plainClick(onClick = onClick) else Modifier
    Row(click.height(NameHeight).padding(horizontal = AppDimens.space4), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(slot.title, Modifier.widthIn(max = 180.dp), color = AppColors.textPrimary, fontSize = AppFonts.body, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (slot.hint.isNotEmpty()) Text(slot.hint, color = AppColors.textSecondary, fontSize = AppFonts.caption, maxLines = 1)
        if (expandable) AppIcon(if (expanded) AppIcons.ARROW_UP else AppIcons.ARROW_DOWN, size = 14.dp)
        if (urgent) Box(Modifier.size(6.dp).background(AppColors.danger, CircleShape))
    }
}

/** 名称那一行的高度 */
internal val NameHeight = 40.dp

/** 从顶部落下来的一块：[header] 是和页面里一样的顶栏，下面是横划卡，[slots] 已经排好顺序。点外面、返回键收起 */
@Composable
internal fun SwitcherPanel(slots: List<HomeSlot>, selected: HomeSlot, top: Float, onSelect: (HomeSlot) -> Unit, onClose: () -> Unit, header: @Composable () -> Unit) {
    BackHandler(onBack = onClose)
    Box(Modifier.fillMaxSize()) {
        Reveal(Modifier.fillMaxSize(), from = RevealFrom.FADE) { Box(Modifier.fillMaxSize().background(AppColors.mask).a11y(i18n("ui_close")).plainClick(onClick = onClose)) }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(bottomStart = 26.dp, bottomEnd = 26.dp)).background(AppColors.pageBg).padding(top = top.dp, bottom = 18.dp)) {
            header()
            Reveal(from = RevealFrom.TOP) {
                LazyRow(Modifier.fillMaxWidth().padding(top = 6.dp), contentPadding = PaddingValues(horizontal = AppDimens.space4), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(slots, key = { it.slot.key }) { s -> Card(s, s.slot.key == selected.slot.key) { onSelect(s) } }
                }
            }
        }
    }
}

/** 一张小卡：名称、图、一项最要紧的信息。正在看的是深色带勾的 */
@Composable
private fun Card(slot: HomeSlot, selected: Boolean, onClick: () -> Unit) {
    if (selected) OnPicture(dark = true) {
        val tint = parseColor(slot.card.tint) ?: AppColors.track
        CardBody(slot, true, Modifier.background(Brush.horizontalGradient(listOf(tint.copy(alpha = 0.1f), tint))), onClick)
    } else CardBody(slot, false, Modifier, onClick)
}

@Composable
private fun CardBody(slot: HomeSlot, selected: Boolean, tint: Modifier, onClick: () -> Unit) {
    val card = slot.card
    val label = listOfNotNull(slot.title, slot.alert, card.value, card.note).filter { it.isNotEmpty() }.joinToString(" ")
    Box(Modifier.a11y(label, selected = selected).pressable(onClick = onClick).width(164.dp).heightIn(min = 112.dp).clip(RoundedCornerShape(AppDimens.radiusCard)).background(AppColors.cardBg).then(tint)) {
        Box(Modifier.align(Alignment.CenterEnd).padding(end = 6.dp, bottom = 10.dp).width(96.dp)) { card.art() }
        Row(Modifier.fillMaxWidth().padding(start = 13.dp, end = 11.dp, top = 11.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            // 有待办时先保证名称完整，待办放不下再省略
            Text(slot.title, if (selected || slot.alert == null) Modifier.weight(1f) else Modifier.widthIn(max = 100.dp), color = AppColors.textPrimary, fontSize = AppFonts.body, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (selected) Box(Modifier.size(18.dp).background(AppColors.textPrimary, CircleShape), contentAlignment = Alignment.Center) { AppIcon(AppIcons.CHECK, size = 12.dp, tint = AppColors.pageBg) }
            else if (slot.alert != null) Text(slot.alert, Modifier.weight(1f), color = AppColors.warning, fontSize = AppFonts.tiny, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 13.dp, end = 13.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(card.value, color = AppColors.textPrimary, fontSize = AppFonts.body, fontWeight = FontWeight.SemiBold, maxLines = 1)
                if (card.note.isNotEmpty()) Text(card.note, color = AppColors.textSecondary, fontSize = AppFonts.tiny, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            when (val bar = card.bar) {
                is SlotBar.Steps -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    repeat(bar.total) { i -> Bar(Modifier.weight(1f), if (i < bar.step) AppColors.textPrimary else if (i == bar.step) AppColors.warning else AppColors.track) }
                }
                is SlotBar.Level -> Box(Modifier.fillMaxWidth()) {
                    Bar(Modifier.fillMaxWidth(), AppColors.track)
                    Bar(Modifier.fillMaxWidth(bar.percent.coerceIn(0, 100) / 100f), if (bar.low) AppColors.warning else AppColors.success)
                }
                null -> Unit
            }
        }
    }
}

@Composable
private fun Bar(modifier: Modifier, color: Color) { Box(modifier.height(3.dp).background(color, CircleShape)) }
