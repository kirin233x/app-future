package com.carai.app.ui.genui.render

import androidx.compose.runtime.Composable
import com.carai.app.domain.genui.binding.Binder
import com.carai.app.domain.genui.binding.DataContext
import com.carai.app.domain.genui.dsl.UiNode
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.ButtonSize
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.DataTable
import com.carai.app.uikit.components.Statistic
import com.carai.app.uikit.components.Text
import com.carai.app.uikit.components.Timeline
import com.carai.app.uikit.components.TimelineItem
import com.carai.app.uikit.components.TimelineState
import com.carai.app.uikit.theme.AppDimens
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.ExperimentalLayoutApi
import com.tencent.kuikly.compose.foundation.layout.FlowRow
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.text.font.FontWeight

/** 一个大数字。没有数据显示「--」 */
@Composable
internal fun GMetric(node: UiNode, ctx: DataContext) {
    val value = Binder.number(node.props["value"], ctx)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AppDimens.space1)) {
        Statistic(text(node, "label", ctx).orEmpty(), value, unit = text(node, "unit", ctx).orEmpty(), decimals = value?.let { Binder.formatNumber(it).substringAfter('.', "").length } ?: 0, animated = false)
        text(node, "note", ctx)?.let { Text(it, color = Tokens.textSecondary, fontSize = Tokens.captionSize) }
    }
}

@Composable
internal fun GTable(node: UiNode, ctx: DataContext) {
    // 没写表头的列不显示；第一列是每行的名字，总是有
    val columns = COLUMNS.filter { node.props[it] != null }
    val template = node.children.first()
    val rows = if (node.props["source"] == null) node.children.map { it to ctx } else Binder.array(node.props["source"], ctx).orEmpty().take(MAX_ROWS).map { template to ctx.withItem(it) }
    Titled(node, ctx) {
        if (rows.isEmpty()) Text("暂无数据", color = Tokens.textSecondary, fontSize = Tokens.captionSize)
        else DataTable(listOf("") + columns.map { text(node, it, ctx).orEmpty() }, rows.map { (row, c) -> listOf(text(row, "label", c).orEmpty()) + columns.map { text(row, it, c) ?: Binder.MISSING } })
    }
}

@Composable
internal fun GTimeline(node: UiNode, ctx: DataContext) {
    val items = Binder.array(node.props["source"], ctx).orEmpty().take(MAX_ROWS).map { ctx.withItem(it) }
    Titled(node, ctx) {
        if (items.isEmpty()) Text("暂无数据", color = Tokens.textSecondary, fontSize = Tokens.captionSize)
        else Timeline(items.map { c ->
            val state = when (Binder.text(node.props["state"], c)) {
                "current" -> TimelineState.CURRENT
                "pending" -> TimelineState.PENDING
                else -> TimelineState.DONE
            }
            TimelineItem(text(node, "text", c).orEmpty(), text(node, "time", c).orEmpty(), state = state)
        })
    }
}

/** 一排操作，放不下就换行 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GActionGroup(node: UiNode, ctx: DataContext, env: RenderEnv) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppDimens.space2), verticalArrangement = Arrangement.spacedBy(AppDimens.space2)) {
        node.children.forEach { b ->
            val label = text(b, "label", ctx).orEmpty()
            val action = b.action ?: return@forEach
            AppButton(label, size = ButtonSize.Small, variant = if (b.enumProp("style") == "secondary") ButtonVariant.Secondary else ButtonVariant.Primary) { env.onAction(action, label) }
        }
    }
}

@Composable
private fun Titled(node: UiNode, ctx: DataContext, content: @Composable () -> Unit) = Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AppDimens.space2)) {
    text(node, "title", ctx)?.let { Text(it, color = Tokens.textSecondary, fontSize = Tokens.captionSize, fontWeight = FontWeight.Medium) }
    content()
}

private val COLUMNS = listOf("a", "b", "c")
internal const val MAX_ROWS = 50
