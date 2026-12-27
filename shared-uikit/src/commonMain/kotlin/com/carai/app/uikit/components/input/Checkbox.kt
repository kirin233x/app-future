package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import com.carai.app.core.i18n.i18n
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.theme.AppMotion
import com.carai.app.uikit.util.CheckRole
import com.carai.app.uikit.util.a11y
import com.carai.app.uikit.util.plainClick
import com.tencent.kuikly.compose.animation.core.animateFloatAsState
import com.tencent.kuikly.compose.animation.core.tween
import com.tencent.kuikly.compose.foundation.Canvas
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.heightIn
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.alpha
import com.tencent.kuikly.compose.ui.geometry.CornerRadius
import com.tencent.kuikly.compose.ui.geometry.Offset
import com.tencent.kuikly.compose.ui.geometry.Size
import com.tencent.kuikly.compose.ui.graphics.Path
import com.tencent.kuikly.compose.ui.graphics.StrokeCap
import com.tencent.kuikly.compose.ui.graphics.StrokeJoin
import com.tencent.kuikly.compose.ui.graphics.drawscope.Stroke
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.dp

/**
 * 复选框。带 [label] 时点文字也能勾选；协议勾选、购物车用 [round] 圆形。
 * `AppCheckbox(agreed, { agreed = it }, label = "我已阅读并同意", round = true)`
 * @param indeterminate 半选（全选框在部分选中时）
 */
@Composable
fun AppCheckbox(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    indeterminate: Boolean = false,
    enabled: Boolean = true,
    round: Boolean = false,
) {
    Row(
        modifier.a11y(state = checkedText(checked, indeterminate)).plainClick(enabled, CheckRole) { onCheckedChange(!checked) }.alpha(if (enabled) 1f else DISABLED_ALPHA),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AppDimens.space2),
    ) {
        CheckMark(checked, indeterminate, round)
        if (label != null) Text(label, style = textStyle())
    }
}

/** 勾选标记本身：底色淡入，对勾沿笔画画出来 */
@Composable
internal fun CheckMark(checked: Boolean, indeterminate: Boolean = false, round: Boolean = false) {
    val on = checked || indeterminate
    val p by animateFloatAsState(if (on) 1f else 0f, tween(AppMotion.NORMAL, easing = AppMotion.standard))
    val brand = AppColors.brand
    val off = AppColors.textHint
    val fg = AppColors.textOnBrand
    Canvas(Modifier.size(CONTROL_SIZE)) {
        val s = size.minDimension
        val r = if (round) s / 2 else s * 0.28f
        val line = 1.5.dp.toPx()
        if (p < 1f) drawRoundRect(off, Offset(line / 2, line / 2), Size(s - line, s - line), CornerRadius(r - line / 2), style = Stroke(line))
        if (p > 0f) {
            drawRoundRect(brand.copy(alpha = p), Offset.Zero, Size(s, s), CornerRadius(r))
            val stroke = Stroke(s * 0.1f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val path = Path()
            if (indeterminate) {
                path.moveTo(s * (0.5f - 0.22f * p), s / 2); path.lineTo(s * (0.5f + 0.22f * p), s / 2)
            } else {
                // 对勾两段：短边占前 1/3 进度，长边占后 2/3
                val a = (p * 3f).coerceAtMost(1f)
                val b = ((p - 1f / 3f) * 1.5f).coerceIn(0f, 1f)
                path.moveTo(s * 0.28f, s * 0.52f)
                path.lineTo(s * (0.28f + 0.16f * a), s * (0.52f + 0.16f * a))
                if (b > 0f) path.lineTo(s * (0.44f + 0.29f * b), s * (0.68f - 0.33f * b))
            }
            drawPath(path, fg, style = stroke)
        }
    }
}

private fun checkedText(checked: Boolean, partly: Boolean = false) =
    if (partly) i18n("ui_partly_checked") else if (checked) i18n("ui_checked") else i18n("ui_unchecked")

internal val CONTROL_SIZE = 20.dp

/**
 * 多选列表。给了 [selectAllText] 时最上面多一行全选（自动处理全选 / 半选 / 清空，禁用项不受影响）。
 * `CheckboxGroup(items, selected, { selected = it }, selectAllText = "全选")`
 * @param max 最多可选几项，选满后其余项置灰
 */
@Composable
fun CheckboxGroup(
    options: List<String>,
    selected: Set<Int>,
    onChange: (Set<Int>) -> Unit,
    modifier: Modifier = Modifier,
    selectAllText: String? = null,
    disabled: Set<Int> = emptySet(),
    max: Int = Int.MAX_VALUE,
) {
    Column(modifier.fillMaxWidth()) {
        if (selectAllText != null) {
            val usable = options.indices.filter { it !in disabled }.toSet()
            // 有上限时最多选到 max 项，选满即视为全选
            val all = usable.isNotEmpty() && (selected.containsAll(usable) || selected.size >= max)
            val room = (max - selected.size).coerceAtLeast(0)
            ChoiceRow(selectAllText, null, true, checkedText(all, !all && selected.isNotEmpty()), { onChange(if (all) selected - usable else selected + (usable - selected).take(room)) }, bold = true) {
                CheckMark(all, indeterminate = !all && selected.isNotEmpty())
            }
            AppDivider()
        }
        options.forEachIndexed { i, text ->
            val on = i in selected
            ChoiceRow(text, null, i !in disabled && (on || selected.size < max), checkedText(on), { onChange(if (on) selected - i else selected + i) }) { CheckMark(on) }
        }
    }
}

/** 单选圆点。单独使用很少见，一般用 [RadioGroup] */
@Composable
fun AppRadio(selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, label: String? = null, enabled: Boolean = true) {
    Row(
        modifier.a11y(selected = selected).plainClick(enabled, CheckRole, onClick).alpha(if (enabled) 1f else DISABLED_ALPHA),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AppDimens.space2),
    ) {
        RadioMark(selected)
        if (label != null) Text(label, style = textStyle())
    }
}

@Composable
internal fun RadioMark(selected: Boolean) {
    val p by animateFloatAsState(if (selected) 1f else 0f, tween(AppMotion.NORMAL, easing = AppMotion.standard))
    val brand = AppColors.brand
    val off = AppColors.textHint
    val dot = AppColors.textOnBrand
    Canvas(Modifier.size(CONTROL_SIZE)) {
        val r = size.minDimension / 2
        val line = 1.5.dp.toPx()
        if (p < 1f) drawCircle(off, r - line / 2, style = Stroke(line))
        if (p > 0f) {
            drawCircle(brand, r * p)
            drawCircle(dot, r * 0.4f * p)
        }
    }
}

/**
 * 单选组。默认竖排（可带 [descriptions]，如支付方式 / 充电策略），选项短时用 [horizontal] 横排。
 * `RadioGroup(listOf("男", "女"), index, { index = it }, horizontal = true)`
 * @param selectedIndex -1 = 都没选
 */
@Composable
fun RadioGroup(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    horizontal: Boolean = false,
    descriptions: List<String>? = null,
    disabled: Set<Int> = emptySet(),
) {
    if (horizontal) {
        Row(modifier, horizontalArrangement = Arrangement.spacedBy(AppDimens.space6), verticalAlignment = Alignment.CenterVertically) {
            options.forEachIndexed { i, text -> AppRadio(i == selectedIndex, { onSelect(i) }, label = text, enabled = i !in disabled) }
        }
    } else {
        Column(modifier.fillMaxWidth()) {
            options.forEachIndexed { i, text -> ChoiceRow(text, descriptions?.getOrNull(i), i !in disabled, if (i == selectedIndex) i18n("ui_selected") else null, { onSelect(i) }) { RadioMark(i == selectedIndex) } }
        }
    }
}

@Composable
private fun ChoiceRow(text: String, description: String?, enabled: Boolean, state: String?, onClick: () -> Unit, bold: Boolean = false, mark: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().a11y(state = state).plainClick(enabled, CheckRole, onClick).alpha(if (enabled) 1f else DISABLED_ALPHA)
            .heightIn(min = AppDimens.touchTarget).padding(vertical = AppDimens.space2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AppDimens.space3),
    ) {
        mark()
        Column(Modifier.weight(1f)) {
            Text(text, style = textStyle(weight = if (bold) FontWeight.Medium else FontWeight.Normal))
            if (description != null) Text(description, Modifier.padding(top = 2.dp), style = textStyle(AppFonts.caption, AppColors.textSecondary))
        }
    }
}
