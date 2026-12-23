package com.carai.app.uikit.components

import com.carai.app.uikit.i18n.UiStrings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.theme.AppMotion
import com.tencent.kuikly.compose.animation.animateColorAsState
import com.tencent.kuikly.compose.animation.core.Animatable
import com.tencent.kuikly.compose.animation.core.animateFloatAsState
import com.tencent.kuikly.compose.animation.core.tween
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.IntrinsicSize
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxHeight
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.foundation.shape.CircleShape
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.graphics.graphicsLayer
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.text.style.TextAlign
import com.tencent.kuikly.compose.ui.text.style.TextOverflow
import com.tencent.kuikly.compose.ui.unit.dp

class StepItem(val title: String, val description: String = "")

private enum class StepStatus { DONE, CURRENT, TODO, ERROR }

private val NodeSize = 24.dp

/**
 * 步骤条：已完成打勾、当前实心、未开始描边，连线颜色随进度推进。
 * @param current 当前步骤下标；等于 items.size 表示全部完成
 * @param error 当前步骤出错（审核驳回、支付失败）
 * @param vertical 纵向：说明文字长、步骤多时用（物流、进度详情）
 * ```
 * Steps(listOf(StepItem("提交"), StepItem("审核"), StepItem("完成")), current = 1)
 * ```
 */
@Composable
fun Steps(items: List<StepItem>, current: Int, modifier: Modifier = Modifier, vertical: Boolean = false, error: Boolean = false) {
    fun status(i: Int) = when { i < current -> StepStatus.DONE; i > current -> StepStatus.TODO; error -> StepStatus.ERROR; else -> StepStatus.CURRENT }
    if (vertical) Column(modifier.fillMaxWidth()) {
        items.forEachIndexed { i, item ->
            // IntrinsicSize：连线高度跟随右侧文字
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                Column(Modifier.fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                    StepNode(i, status(i))
                    if (i < items.lastIndex) StepLine(i < current, vertical = true, Modifier.weight(1f).padding(vertical = AppDimens.space1).width(2.dp))
                }
                StepText(item, status(i), Modifier.weight(1f).padding(start = AppDimens.space3, top = 2.dp, bottom = if (i < items.lastIndex) AppDimens.space5 else 0.dp), TextAlign.Start)
            }
        }
    } else Row(modifier.fillMaxWidth()) {
        items.forEachIndexed { i, item ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    val line = Modifier.weight(1f).height(2.dp)
                    if (i > 0) StepLine(i <= current, vertical = false, line, from = 0.5f) else Box(line)
                    Box(Modifier.padding(horizontal = AppDimens.space1)) { StepNode(i, status(i)) }
                    if (i < items.lastIndex) StepLine(i < current, vertical = false, line, to = 0.5f) else Box(line)
                }
                StepText(item, status(i), Modifier.padding(top = AppDimens.space2, start = AppDimens.space1, end = AppDimens.space1), TextAlign.Center)
            }
        }
    }
}

@Composable
private fun StepNode(index: Int, status: StepStatus) {
    val brand = AppColors.brand
    val color = if (status == StepStatus.ERROR) AppColors.danger else brand
    val bg by animateColorAsState(
        when (status) { StepStatus.DONE -> AppColors.brandSoft; StepStatus.TODO -> AppColors.subtleBg; else -> color }, tween(AppMotion.NORMAL),
    )
    Box(Modifier.size(NodeSize).background(bg, CircleShape), contentAlignment = Alignment.Center) {
        when (status) {
            StepStatus.DONE -> AppIcon(AppIcons.CHECK, size = 14.dp, tint = brand)
            StepStatus.ERROR -> AppIcon(AppIcons.CLOSE, size = 14.dp, tint = AppColors.textOnBrand)
            else -> Text(
                "${index + 1}",
                style = TextStyle(fontSize = AppFonts.caption, color = if (status == StepStatus.CURRENT) AppColors.textOnBrand else AppColors.textSecondary, fontWeight = FontWeight.SemiBold),
            )
        }
    }
}

/**
 * 连线从前往后“长”出来，而不是整条变色。
 * 横向时两个节点之间由两段拼成，[from]..[to] 是本段在整条线里的区间，保证两段首尾相接地长。
 */
@Composable
private fun StepLine(done: Boolean, vertical: Boolean, modifier: Modifier, from: Float = 0f, to: Float = 1f) {
    val fill = animateFloatAsState(if (done) 1f else 0f, tween(AppMotion.SLOW, easing = AppMotion.standard))
    Box(modifier.background(AppColors.divider)) {
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                val part = ((fill.value - from) / (to - from)).coerceIn(0f, 1f)
                if (vertical) { scaleY = part; translationY = -size.height * (1 - part) / 2 } else { scaleX = part; translationX = -size.width * (1 - part) / 2 }
                alpha = if (part > 0.01f) 1f else 0f
            }.background(AppColors.brand),
        )
    }
}

@Composable
private fun StepText(item: StepItem, status: StepStatus, modifier: Modifier, align: TextAlign) {
    val color = when (status) { StepStatus.ERROR -> AppColors.danger; StepStatus.CURRENT -> AppColors.textPrimary; StepStatus.DONE -> AppColors.textBody; StepStatus.TODO -> AppColors.textSecondary }
    Column(modifier, horizontalAlignment = if (align == TextAlign.Center) Alignment.CenterHorizontally else Alignment.Start) {
        Text(item.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontSize = AppFonts.caption, color = color, textAlign = align, fontWeight = if (status == StepStatus.CURRENT || status == StepStatus.ERROR) FontWeight.SemiBold else FontWeight.Normal))
        if (item.description.isNotEmpty()) Text(item.description, Modifier.padding(top = 2.dp), style = TextStyle(fontSize = AppFonts.tiny, color = AppColors.textSecondary, textAlign = align))
    }
}

/**
 * 步骤导航器：步骤条 + 当前步内容 + 底部「上一步 / 下一步」，用于绑车、预约、开票等分步表单。
 * @param canNext 当前步校验通过才可继续
 * @param onStep 切换到某一步；最后一步点「[finishText]」走 [onFinish]
 */
@Composable
fun StepNavigator(
    items: List<StepItem>,
    current: Int,
    onStep: (Int) -> Unit,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier,
    canNext: Boolean = true,
    finishText: String = UiStrings.current.done,
    content: @Composable (step: Int) -> Unit,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AppDimens.space4)) {
        Steps(items, current)
        // 新内容从前进方向滑入
        val enter = remember { Animatable(1f) }
        var last by remember { mutableStateOf(current) }
        var direction by remember { mutableStateOf(1f) }
        LaunchedEffect(current) {
            if (current == last) return@LaunchedEffect
            direction = if (current > last) 1f else -1f
            last = current
            enter.snapTo(0f)
            enter.animateTo(1f, tween(AppMotion.SLOW, easing = AppMotion.enter))
        }
        Box(Modifier.fillMaxWidth().graphicsLayer { alpha = enter.value; translationX = direction * (1f - enter.value) * 40.dp.toPx() }) { content(current) }
        Row(horizontalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
            if (current > 0) AppButton(UiStrings.current.previous, Modifier.weight(1f), variant = ButtonVariant.Secondary) { onStep(current - 1) }
            AppButton(if (current >= items.lastIndex) finishText else UiStrings.current.next, Modifier.weight(1f), enabled = canNext) { if (current >= items.lastIndex) onFinish() else onStep(current + 1) }
        }
    }
}
