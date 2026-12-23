package com.carai.app.uikit.components

import com.carai.app.uikit.i18n.UiStrings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.IconData
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.theme.AppMotion
import com.carai.app.uikit.util.throttleClick
import com.tencent.kuikly.compose.animation.core.animateFloatAsState
import com.tencent.kuikly.compose.animation.core.tween
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxHeight
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.foundation.text.InlineTextContent
import com.tencent.kuikly.compose.foundation.text.appendInlineContent
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clipToBounds
import com.tencent.kuikly.compose.ui.graphics.Brush
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.layout.Layout
import com.tencent.kuikly.compose.ui.platform.LocalDensity
import com.tencent.kuikly.compose.ui.text.AnnotatedString
import com.tencent.kuikly.compose.ui.text.LinkAnnotation
import com.tencent.kuikly.compose.ui.text.LinkInteractionListener
import com.tencent.kuikly.compose.ui.text.Placeholder
import com.tencent.kuikly.compose.ui.text.SpanStyle
import com.tencent.kuikly.compose.ui.text.TextLinkStyles
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.text.style.TextAlign
import com.tencent.kuikly.compose.ui.text.style.TextDecoration
import com.tencent.kuikly.compose.ui.text.style.TextOverflow
import com.tencent.kuikly.compose.ui.text.withLink
import com.tencent.kuikly.compose.ui.unit.Constraints
import com.tencent.kuikly.compose.ui.unit.TextUnit
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.compose.ui.unit.sp
import kotlin.math.roundToInt

/** [RichText] 的内容构建器 */
class RichTextScope internal constructor(private val linkColor: Color) {
    internal val builder = AnnotatedString.Builder()
    internal val icons = linkedMapOf<String, InlineIcon>()

    internal class InlineIcon(val icon: IconData, val tint: Color, val size: TextUnit)

    /** 普通文字；[color] / [size] / [bold] / [strike] 只影响这一段 */
    fun text(value: String, color: Color = Color.Unspecified, size: TextUnit = TextUnit.Unspecified, bold: Boolean = false, strike: Boolean = false) {
        if (value.isEmpty()) return
        val start = builder.length
        builder.append(value)
        if (color != Color.Unspecified || size != TextUnit.Unspecified || bold || strike) {
            builder.addStyle(SpanStyle(color = color, fontSize = size, fontWeight = if (bold) FontWeight.Bold else null, textDecoration = if (strike) TextDecoration.LineThrough else null), start, builder.length)
        }
    }

    /** 可点击的文字（协议、话题、@某人） */
    fun link(value: String, color: Color = linkColor, underline: Boolean = false, onClick: () -> Unit) {
        val style = SpanStyle(color = color, textDecoration = if (underline) TextDecoration.Underline else null)
        builder.withLink(LinkAnnotation.Clickable(value, TextLinkStyles(style), LinkInteractionListener { onClick() })) { append(value) }
    }

    /** 行内图标，大小用 sp，和文字一起缩放 */
    fun icon(icon: IconData, tint: Color = linkColor, size: TextUnit = 16.sp) {
        val id = "icon${icons.size}"
        icons[id] = InlineIcon(icon, tint, size)
        builder.appendInlineContent(id)
    }
}

/**
 * 图文混排：一段文字里混用颜色、字号、粗细、链接、图标。
 * ```
 * RichText {
 *     text("我已阅读并同意")
 *     link("《用户协议》") { openAgreement() }
 * }
 * ```
 */
@Composable
fun RichText(
    modifier: Modifier = Modifier,
    color: Color = AppColors.textBody,
    size: TextUnit = AppFonts.body,
    lineHeight: TextUnit = TextUnit.Unspecified,
    align: TextAlign = TextAlign.Start,
    maxLines: Int = Int.MAX_VALUE,
    content: @Composable RichTextScope.() -> Unit,
) {
    val scope = RichTextScope(AppColors.brand)
    scope.content()
    val inline = scope.icons.mapValues { (_, i) ->
        InlineTextContent(Placeholder(i.size, i.size)) { AppIcon(i.icon, size = i.size.value.dp, tint = i.tint) }
    }
    // Android 上指定行高时，占位图标按去掉行距后的行居中，会比文字高：有图标就用自然行高
    val line = if (lineHeight != TextUnit.Unspecified) lineHeight else if (inline.isEmpty()) size * 1.5f else TextUnit.Unspecified
    Text(scope.builder.toAnnotatedString(), modifier, color = color, fontSize = size, lineHeight = line, textAlign = align, maxLines = maxLines, overflow = TextOverflow.Ellipsis, inlineContent = inline)
}

/**
 * 长文字折叠：超过 [collapsedLines] 行时收起，行尾显示「展开」，展开 / 收起有高度动画。没超过时就是普通文字。
 * @param background 所在背景色：收起时用它做渐隐，让「展开」盖在最后一行上
 */
@Composable
fun ExpandableText(
    text: String,
    modifier: Modifier = Modifier,
    collapsedLines: Int = 3,
    color: Color = AppColors.textBody,
    size: TextUnit = AppFonts.body,
    background: Color = AppColors.cardBg,
) {
    var expanded by remember(text) { mutableStateOf(false) }
    var overflow by remember(text) { mutableStateOf(false) }
    val lineHeight = size * 1.5f
    val fraction by animateFloatAsState(if (expanded) 1f else 0f, tween(AppMotion.NORMAL, easing = AppMotion.standard))
    Column(modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.BottomEnd) {
            // Kuikly 的 Text 不返回行数和是否截断：文字始终完整测量，按固定行高裁剪容器
            Layout(content = { Text(text, color = color, fontSize = size, lineHeight = lineHeight) }, modifier = Modifier.fillMaxWidth().clipToBounds()) { measurables, constraints ->
                val p = measurables[0].measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
                val limit = (lineHeight.toPx() * collapsedLines).roundToInt()
                overflow = p.height > limit + lineHeight.toPx() / 2
                val h = if (!overflow) p.height else limit + ((p.height - limit) * fraction).roundToInt()
                layout(p.width, h) { p.place(0, 0) }
            }
            if (overflow && !expanded) {
                Row(Modifier.height(with(LocalDensity.current) { lineHeight.toDp() }), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(32.dp).fillMaxHeight().background(Brush.horizontalGradient(listOf(background.copy(alpha = 0f), background))))
                    Box(Modifier.fillMaxHeight().background(background).throttleClick { expanded = true }.padding(start = AppDimens.space1), contentAlignment = Alignment.Center) {
                        Text(UiStrings.current.expand, color = AppColors.brand, fontSize = size)
                    }
                }
            }
        }
        if (overflow && expanded) Text(UiStrings.current.collapse, Modifier.throttleClick { expanded = false }.padding(top = AppDimens.space1, end = AppDimens.space4, bottom = AppDimens.space1), color = AppColors.brand, fontSize = size)
    }
}
