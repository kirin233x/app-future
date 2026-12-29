package com.carai.app.ui.genui.render

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.carai.app.core.log.Logger
import com.carai.app.domain.genui.binding.Binder
import com.carai.app.domain.genui.binding.DataContext
import com.carai.app.domain.genui.dsl.ActionBinding
import com.carai.app.domain.genui.dsl.UiNode
import com.carai.app.domain.genui.registry.ComponentRegistry
import com.carai.app.uikit.components.Text
import com.carai.app.uikit.components.graphics.BarChart
import com.carai.app.uikit.components.graphics.ChartSeries
import com.carai.app.uikit.components.graphics.LineChart
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppFonts
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.clickable
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.heightIn
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.foundation.shape.CircleShape
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.material3.CircularProgressIndicator
import com.tencent.kuikly.compose.material3.LinearProgressIndicator
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.semantics.Role
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.compose.ui.unit.sp

/** 画一个业务组件。[key] 用于保存状态 */
typealias CardRenderer = @Composable (node: UiNode, data: DataContext, key: String) -> Unit

/** 渲染时由宿主提供的能力。[cards] 是业务组件的画法，按组件名；没有的不显示 */
class RenderEnv(val onAction: (ActionBinding, label: String) -> Unit, val cards: Map<String, CardRenderer> = emptyMap())

private val registry = ComponentRegistry.default()
private val log = Logger("GenUi")

/** 读取枚举属性（可能是字面量，也可能是 $ref），非法值退回默认值 */
private fun enumOf(node: UiNode, name: String, ctx: DataContext): String? {
    val spec = registry[node.type]?.prop(name) ?: return null
    val v = Binder.text(node.props[name], ctx)
    return v?.takeIf { it in spec.enumValues } ?: spec.default
}

internal fun text(node: UiNode, name: String, ctx: DataContext): String? = Binder.text(node.props[name], ctx)

/**
 * 把 UiNode 映射到 Kuikly Compose 组件。样式全部来自 [Tokens]。
 */
@Composable
fun RenderNode(node: UiNode, ctx: DataContext, env: RenderEnv, key: String) {
    when (node.type) {
        "Column" -> GColumn(node, ctx, env, key)
        "Row" -> GRow(node, ctx, env, key)
        "Text" -> GText(node, ctx)
        "Gauge" -> GGauge(node, ctx)
        "StatusBadge" -> GStatusBadge(enumOf(node, "level", ctx), text(node, "text", ctx).orEmpty())
        "List" -> GList(node, ctx, env, key)
        "ListItem" -> GListItem(node, ctx, env, divider = false)
        "Chart" -> GChart(node, ctx)
        "Button" -> GButton(node, ctx, env)
        "Metric" -> GMetric(node, ctx)
        "Table" -> GTable(node, ctx)
        "Timeline" -> GTimeline(node, ctx)
        "ActionGroup" -> GActionGroup(node, ctx, env)
        else -> env.cards[node.type]?.invoke(node, ctx, key) ?: log.w("组件 ${node.type} 没有登记画法，不显示")
    }
}

@Composable
private fun GColumn(node: UiNode, ctx: DataContext, env: RenderEnv, key: String) {
    val card = node.enumProp("container") == "card"
    val modifier = if (card) {
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Tokens.radiusBlock)).background(Tokens.subtleBg).padding(12.dp)
    } else Modifier.fillMaxWidth()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Tokens.gap)) {
        node.children.forEachIndexed { i, child -> RenderNode(child, ctx, env, "$key/$i") }
    }
}

@Composable
private fun GRow(node: UiNode, ctx: DataContext, env: RenderEnv, key: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        node.children.forEachIndexed { i, child ->
            Box(Modifier.weight(1f)) { RenderNode(child, ctx, env, "$key/$i") }
        }
    }
}

@Composable
private fun GText(node: UiNode, ctx: DataContext) {
    val value = text(node, "text", ctx).orEmpty()
    when (enumOf(node, "style", ctx)) {
        "title" -> Text(value, color = Tokens.textPrimary, fontSize = Tokens.titleSize, fontWeight = FontWeight.Bold)
        "caption" -> Text(value, color = Tokens.textSecondary, fontSize = Tokens.captionSize)
        else -> Text(value, color = Tokens.textBody, fontSize = Tokens.bodySize)
    }
}

@Composable
fun GStatusBadge(level: String?, value: String) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Tokens.radiusSmall)).background(Tokens.levelSoft(level))
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(Tokens.levelColor(level)))
        Box(Modifier.width(8.dp))
        Text(value, color = Tokens.levelColor(level), fontSize = 14.sp * AppFonts.scale, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun GGauge(node: UiNode, ctx: DataContext) {
    val label = text(node, "label", ctx).orEmpty()
    val unit = text(node, "unit", ctx).orEmpty()
    val value = Binder.number(node.props["value"], ctx)
    val max = Binder.number(node.props["max"], ctx) ?: if (unit == "%") 100.0 else null
    val level = enumOf(node, "level", ctx)
    val color = if (level == "normal") Tokens.brand else Tokens.levelColor(level)
    val valueText = value?.let(Binder::formatNumber) ?: Binder.MISSING
    val progress = if (value != null && max != null && max > 0) (value / max).toFloat().coerceIn(0f, 1f) else null

    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Tokens.radiusBlock)).background(Tokens.subtleBg).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(label, color = Tokens.textSecondary, fontSize = Tokens.captionSize)
        if (enumOf(node, "variant", ctx) == "ring") {
            Box(Modifier.size(84.dp).align(Alignment.CenterHorizontally), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    progress = { progress ?: 0f },
                    modifier = Modifier.size(84.dp),
                    color = color,
                    strokeWidth = 7.dp,
                    trackColor = Tokens.divider,
                )
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(valueText, color = Tokens.textPrimary, fontSize = 20.sp * AppFonts.scale, fontWeight = FontWeight.Bold)
                    Text(unit, color = Tokens.textSecondary, fontSize = 11.sp * AppFonts.scale, modifier = Modifier.padding(bottom = 2.dp))
                }
            }
        } else {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(valueText, color = if (level == "normal") Tokens.textPrimary else color, fontSize = Tokens.metricSize, fontWeight = FontWeight.Bold)
                Box(Modifier.width(4.dp))
                Text(unit, color = Tokens.textSecondary, fontSize = Tokens.captionSize, modifier = Modifier.padding(bottom = 3.dp))
                max?.let {
                    Box(Modifier.weight(1f))
                    Text("/ ${Binder.formatNumber(it)} $unit", color = Tokens.textSecondary, fontSize = 12.sp * AppFonts.scale, modifier = Modifier.padding(bottom = 3.dp))
                }
            }
            if (progress != null) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                    color = color,
                    trackColor = Tokens.divider,
                )
            }
        }
    }
}

@Composable
private fun GList(node: UiNode, ctx: DataContext, env: RenderEnv, key: String) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        text(node, "title", ctx)?.let {
            Text(it, color = Tokens.textSecondary, fontSize = Tokens.captionSize, fontWeight = FontWeight.Medium)
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(Tokens.radiusBlock)).background(Tokens.subtleBg)) {
            val source = node.props["source"]
            if (source != null) {
                val template = node.children.firstOrNull() ?: return@Column
                val array = Binder.array(source, ctx)
                if (array == null || array.isEmpty()) {
                    Text("暂无数据", color = Tokens.textSecondary, fontSize = Tokens.captionSize, modifier = Modifier.padding(12.dp))
                } else {
                    array.take(MAX_ROWS).forEachIndexed { i, el -> GListItem(template, ctx.withItem(el), env, divider = i > 0) }
                }
            } else {
                node.children.forEachIndexed { i, child -> GListItem(child, ctx, env, divider = i > 0) }
            }
        }
    }
}

@Composable
private fun GListItem(node: UiNode, ctx: DataContext, env: RenderEnv, divider: Boolean) {
    val title = text(node, "title", ctx).orEmpty()
    val action = node.action
    Column(Modifier.fillMaxWidth()) {
        if (divider) Box(Modifier.fillMaxWidth().height(1.dp).padding(horizontal = 12.dp).background(Tokens.divider))
        Row(
            Modifier.fillMaxWidth()
                .then(if (action != null) Modifier.clickable(role = Role.Button) { env.onAction(action, title) } else Modifier)
                .padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, color = Tokens.textPrimary, fontSize = Tokens.bodySize)
                text(node, "subtitle", ctx)?.let { Text(it, color = Tokens.textSecondary, fontSize = 12.sp * AppFonts.scale) }
            }
            text(node, "trailing", ctx)?.let {
                val level = enumOf(node, "level", ctx)
                Text(it, color = if (level == "normal") Tokens.textBody else Tokens.levelColor(level), fontSize = 14.sp * AppFonts.scale, fontWeight = FontWeight.Medium)
            }
            if (action != null) Text("  ›", color = Tokens.textSecondary, fontSize = 16.sp * AppFonts.scale)
        }
    }
}

@Composable
private fun GChart(node: UiNode, ctx: DataContext) {
    val points = remember(node, ctx) { Binder.points(node.props["source"], node.props["label"], node.props["value"], ctx) }
    val title = text(node, "title", ctx).orEmpty()
    val labels = points.map { it.first }
    val series = listOf(ChartSeries(title, points.map { it.second }))
    val unit = text(node, "unit", ctx).orEmpty()
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (title.isNotEmpty()) Text(title, color = Tokens.textSecondary, fontSize = Tokens.captionSize, fontWeight = FontWeight.Medium)
        if (enumOf(node, "variant", ctx) == "line") LineChart(labels, series, height = CHART_HEIGHT, unit = unit) else BarChart(labels, series, height = CHART_HEIGHT, unit = unit)
    }
}

private val CHART_HEIGHT = 160.dp

@Composable
private fun GButton(node: UiNode, ctx: DataContext, env: RenderEnv) {
    val label = text(node, "label", ctx).orEmpty()
    val action = node.action ?: return
    DemoButton(label, primary = enumOf(node, "style", ctx) != "secondary") { env.onAction(action, label) }
}

/** 统一的按钮样式（DSL 按钮和车控面板共用） */
@Composable
fun DemoButton(
    label: String,
    primary: Boolean = true,
    danger: Boolean = false,
    enabled: Boolean = true,
    modifier: Modifier = Modifier.fillMaxWidth(),
    onClick: () -> Unit,
) {
    val bg = when {
        !enabled -> Tokens.divider
        danger -> Tokens.danger
        primary -> Tokens.brand
        else -> Tokens.brandSoft
    }
    val fg = when {
        !enabled -> Tokens.textSecondary
        primary || danger -> AppColors.on(bg)
        else -> Tokens.brand
    }
    Box(
        modifier.heightIn(min = 42.dp).clip(RoundedCornerShape(10.dp)).background(bg)
            .then(if (enabled) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = fg, fontSize = 15.sp * AppFonts.scale, fontWeight = FontWeight.Medium)
    }
}
