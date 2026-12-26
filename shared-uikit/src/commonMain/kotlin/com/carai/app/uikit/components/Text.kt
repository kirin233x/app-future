package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import com.carai.app.core.platform.PlatformType
import com.carai.app.uikit.page.Kit
import com.tencent.kuikly.compose.foundation.text.InlineTextContent
import com.tencent.kuikly.compose.material3.LocalTextStyle
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.layout.layout
import com.tencent.kuikly.compose.ui.text.AnnotatedString
import com.tencent.kuikly.compose.ui.text.TextLayoutResult
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.text.style.TextAlign
import com.tencent.kuikly.compose.ui.text.style.TextDecoration
import com.tencent.kuikly.compose.ui.text.style.TextOverflow
import com.tencent.kuikly.compose.ui.unit.TextUnit
import com.tencent.kuikly.compose.material3.Text as KuiklyText

/**
 * 文字。页面和组件都用它，不直接用 Kuikly 的 `material3.Text`：后者在鸿蒙上居中、右对齐时位置会偏，这里统一修正。
 *
 * 原因：鸿蒙渲染层（Kuikly 2.32.0 的 KRRichTextShadow）按「允许的最大宽度」对齐，却按文字的实际宽度给框，
 * 两者差多少，文字就往右偏多少，可用宽度越大偏得越多。升级 Kuikly 后用组件目录「字号」里的「对齐」检查，修好了就可以去掉 [alignedText]。
 */
@Composable
fun Text(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontWeight: FontWeight? = null,
    textDecoration: TextDecoration? = null,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    onTextLayout: ((TextLayoutResult) -> Unit)? = null,
    style: TextStyle = LocalTextStyle.current,
) = KuiklyText(
    text, modifier.alignedText(textAlign ?: style.textAlign), color, fontSize, fontWeight = fontWeight, textDecoration = textDecoration,
    textAlign = textAlign, lineHeight = lineHeight, overflow = overflow, softWrap = softWrap, maxLines = maxLines, onTextLayout = onTextLayout, style = style,
)

/** 富文本 */
@Composable
fun Text(
    text: AnnotatedString,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontWeight: FontWeight? = null,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    inlineContent: Map<String, InlineTextContent> = emptyMap(),
    onTextLayout: (TextLayoutResult) -> Unit = {},
    style: TextStyle = LocalTextStyle.current,
) = KuiklyText(
    text, modifier.alignedText(textAlign ?: style.textAlign), color, fontSize, fontWeight = fontWeight, textAlign = textAlign, lineHeight = lineHeight,
    overflow = overflow, softWrap = softWrap, maxLines = maxLines, inlineContent = inlineContent, onTextLayout = onTextLayout, style = style,
)

private fun Modifier.alignedText(align: TextAlign): Modifier {
    val alwaysRight = align == TextAlign.Unspecified || align == TextAlign.Start || align == TextAlign.Left
    return if (alwaysRight || Kit.core.device.platform != PlatformType.OHOS) this else exactTextWidth()
}

/**
 * 先问文字不换行要多宽，再把宽度定死去排版，这样「允许的最大宽度」和框一样宽，对齐就不会偏。
 * 放不下要换行时用满可用宽度。多留 1 像素，避免取整误差把最后一个字挤到下一行。
 */
private fun Modifier.exactTextWidth(): Modifier = layout { measurable, constraints ->
    val width = if (constraints.hasFixedWidth) constraints.maxWidth
    else (measurable.maxIntrinsicWidth(constraints.maxHeight) + 1).coerceIn(constraints.minWidth, constraints.maxWidth)
    val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
}
