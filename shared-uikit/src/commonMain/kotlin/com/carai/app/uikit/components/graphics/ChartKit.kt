package com.carai.app.uikit.components.graphics

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.theme.AppMotion
import com.tencent.kuikly.compose.animation.core.Animatable
import com.tencent.kuikly.compose.animation.core.tween
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.border
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.ExperimentalLayoutApi
import com.tencent.kuikly.compose.foundation.layout.FlowRow
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.shape.CircleShape
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.draw.shadow
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.dp

/**
 * 图表系列色：顺序固定，已按色觉障碍与深浅底色校验过相邻可分辨性，不要打乱或临时加色；超过 6 类请合并为「其他」。
 * 颜色跟着实体走：筛选掉一个系列后其余系列不能变色，此时用 [ChartSeries.color] 指定。
 */
object ChartColors {
    private val light = listOf(Color(0xFF2F6BFF), Color(0xFFF47230), Color(0xFF00B894), Color(0xFFF2A600), Color(0xFFEE7FAC), Color(0xFF6A4CE2))
    private val dark = listOf(Color(0xFF4D82FF), Color(0xFFE76624), Color(0xFF00A888), Color(0xFFD28E05), Color(0xFFE24D8B), Color(0xFF9887EF))

    val series: List<Color> @Composable get() = if (AppColors.isDark) dark else light

    /** 「其他」用中性灰，不占用系列色 */
    val other: Color @Composable get() = AppColors.disabled
}

/**
 * 一个数据系列。[values] 与图表的 labels 一一对应，null = 当天没有数据（折线断开，不当作 0）
 * @param color null 时按顺序取 [ChartColors]
 */
@Immutable
data class ChartSeries(val name: String, val values: List<Double?>, val color: Color? = null)

@Composable
internal fun List<ChartSeries>.colors(): List<Color> {
    val palette = ChartColors.series
    return mapIndexed { i, s -> s.color ?: palette[i % palette.size] }
}

/** 入场进度 0→1，只在第一次出现时播放；数据更新直接变化，不重播 */
@Composable
internal fun rememberChartProgress(): State<Float> {
    val anim = remember { Animatable(0f) }
    LaunchedEffect(Unit) { anim.animateTo(1f, tween(AppMotion.SLOW * 2, easing = AppMotion.enter)) }
    return anim.asState()
}

/** 图例：两个及以上系列才需要；文字用正文色，只有色块带系列色 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChartLegend(names: List<String>, colors: List<Color>, modifier: Modifier = Modifier) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(AppDimens.space4), verticalArrangement = Arrangement.spacedBy(AppDimens.space1)) {
        names.forEachIndexed { i, name ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(colors[i]))
                Text(name, style = TextStyle(fontSize = AppFonts.tiny, color = AppColors.textSecondary))
            }
        }
    }
}

@Composable
internal fun ChartEmpty(text: String, modifier: Modifier) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(AppDimens.space2)) {
            AppIcon(AppIcons.CHART, size = 32.dp, tint = AppColors.disabled)
            Text(text, style = TextStyle(fontSize = AppFonts.caption, color = AppColors.textSecondary))
        }
    }
}

/** 选中一个类目时的浮层：标题 + 每个系列的数值 */
@Composable
internal fun ChartTooltip(title: String, rows: List<Triple<Color, String, String>>) {
    val shape = RoundedCornerShape(AppDimens.radiusSmall)
    Column(
        Modifier.shadow(6.dp, shape).background(if (AppColors.isDark) AppColors.subtleBg else AppColors.cardBg, shape)
            .border(0.5.dp, AppColors.divider, shape).padding(horizontal = 10.dp, vertical = AppDimens.space2),
        verticalArrangement = Arrangement.spacedBy(AppDimens.space1),
    ) {
        Text(title, style = TextStyle(fontSize = AppFonts.tiny, color = AppColors.textSecondary))
        rows.forEach { (color, name, value) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(color))
                if (name.isNotEmpty()) Text(name, style = TextStyle(fontSize = AppFonts.tiny, color = AppColors.textBody))
                Text(value, style = TextStyle(fontSize = AppFonts.caption, color = AppColors.textPrimary, fontWeight = FontWeight.Medium))
            }
        }
    }
}
