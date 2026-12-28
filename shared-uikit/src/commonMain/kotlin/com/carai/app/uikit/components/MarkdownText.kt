package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.i18n
import com.carai.app.core.markdown.Markdown
import com.carai.app.core.markdown.MarkdownStream
import com.carai.app.core.markdown.MdAlign
import com.carai.app.core.markdown.MdBlock
import com.carai.app.core.markdown.MdSpan
import com.carai.app.core.router.LinkSource
import com.carai.app.core.util.WebUrlRules
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.page.Kit
import com.carai.app.uikit.router.rememberLinkOpener
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.a11y
import com.carai.app.uikit.util.throttleClick
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.gestures.detectTapGestures
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.BoxWithConstraints
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.IntrinsicSize
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxHeight
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.foundation.lazy.LazyRow
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.foundation.text.selection.LocalTextSelectionColors
import com.tencent.kuikly.compose.foundation.text.selection.TextSelectionColors
import com.tencent.kuikly.compose.text.SelectionContainer
import com.tencent.kuikly.compose.text.TextSelectionType
import com.tencent.kuikly.compose.text.rememberSelectionContainerState
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.input.pointer.pointerInput
import com.tencent.kuikly.compose.ui.layout.ContentScale
import com.tencent.kuikly.compose.ui.semantics.heading
import com.tencent.kuikly.compose.ui.semantics.semantics
import com.tencent.kuikly.compose.ui.text.AnnotatedString
import com.tencent.kuikly.compose.ui.text.LinkAnnotation
import com.tencent.kuikly.compose.ui.text.LinkInteractionListener
import com.tencent.kuikly.compose.ui.text.SpanStyle
import com.tencent.kuikly.compose.ui.text.TextLinkStyles
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.buildAnnotatedString
import com.tencent.kuikly.compose.ui.text.font.FontFamily
import com.tencent.kuikly.compose.ui.text.font.FontStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.text.style.TextAlign
import com.tencent.kuikly.compose.ui.text.style.TextDecoration
import com.tencent.kuikly.compose.ui.text.withLink
import com.tencent.kuikly.compose.ui.text.withStyle
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.TextUnit
import com.tencent.kuikly.compose.ui.unit.dp

/**
 * 显示 Markdown：助手的回答、说明、公告都用它，支持的语法见 docs/modules/markdown.md。长按可以选字复制。
 * ```
 * MarkdownText("本周开了 **128 公里**，[查看报告](carai://report)")
 * MarkdownText(answer, streaming = true)   // 还在生成：只重新处理最后一段
 * ```
 * 内容当作不可信的：原始 HTML 只显示文字；链接按外部链接处理，只能打开对外开放的页面和网页；它没有办法触发任何操作。
 * @param streaming 文字还在变长。没写完的强调、代码、链接先按写完了显示
 * @param imageHosts 允许显示图片的域名（含子域名），只加载 https；其余图片显示成链接，不会自动请求
 * @param onLink 自己处理链接；不传时走 [rememberLinkOpener]
 */
@Composable
fun MarkdownText(
    text: String,
    modifier: Modifier = Modifier,
    streaming: Boolean = false,
    color: Color = AppColors.textPrimary,
    imageHosts: List<String> = emptyList(),
    onLink: ((String) -> Unit)? = null,
) {
    val stream = remember { MarkdownStream() }
    val blocks = remember(text, streaming) { stream.update(text).let { if (streaming) it else stream.finish() } }
    val open = rememberLinkOpener(source = LinkSource.H5)
    val env = MarkdownEnv(color, AppColors.brand, AppColors.subtleBg, WebUrlRules(imageHosts), onLink ?: { open(it) })
    if (blocks.isEmpty()) return
    // 还在变长的文字不能选：内容一变选区就错位了
    if (streaming) Blocks(blocks, env, modifier) else Selectable(modifier) { Blocks(blocks, env) }
}

/** 绘制需要的公共数据；链接回调每次重组都是新的，不参与比较，否则没变的块也会重画 */
private class MarkdownEnv(val color: Color, val link: Color, val codeBg: Color, val images: WebUrlRules, val onLink: (String) -> Unit) {
    fun showsImage(url: String) = images.allowedHosts.isNotEmpty() && url.startsWith("https://") && images.hostAllowed(url)
    override fun equals(other: Any?) = other is MarkdownEnv && color == other.color && link == other.link && codeBg == other.codeBg && images == other.images
    override fun hashCode() = color.hashCode()
}

/** 长按选中一句，选好后下面出现「复制 / 全选 / 取消」。原生只负责画选区，菜单要自己放 */
@Composable
private fun Selectable(modifier: Modifier, content: @Composable () -> Unit) {
    val state = rememberSelectionContainerState()
    val overlay = LocalOverlay.current
    var selecting by remember { mutableStateOf(false) }
    val brand = AppColors.brand
    fun cancel() { state.clearSelection(); selecting = false }
    Column(modifier) {
        CompositionLocalProvider(LocalTextSelectionColors provides TextSelectionColors(brand, brand.copy(alpha = 0.3f))) {
            SelectionContainer(
                state,
                Modifier.pointerInput(Unit) { detectTapGestures(onLongPress = { state.createSelection(it.x, it.y, TextSelectionType.SENTENCE); selecting = true }, onTap = { if (selecting) cancel() }) },
                onSelectCancel = { selecting = false },
            ) { content() }
        }
        if (selecting) Row(Modifier.padding(top = AppDimens.space2), horizontalArrangement = Arrangement.spacedBy(AppDimens.space2)) {
            Chip(i18n("common_copy"), selected = true) {
                state.getSelection { parts ->
                    Kit.core.system.copyToClipboard(parts.joinToString("\n"))
                    overlay.toast(i18n("ui_copied"))
                    cancel()
                }
            }
            Chip(i18n("ui_select_all"), selected = false) { state.createSelectionAll() }
            Chip(i18n("ui_cancel"), selected = false) { cancel() }
        }
    }
}

@Composable
private fun Blocks(blocks: List<MdBlock>, env: MarkdownEnv, modifier: Modifier = Modifier, spacing: Dp = AppDimens.space2) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(spacing)) {
        blocks.forEachIndexed { i, b -> key(i) { Block(b, env) } }
    }
}

/** 参数都没变时整块跳过：流式输出时只有最后一块会重画 */
@Composable
private fun Block(block: MdBlock, env: MarkdownEnv) {
    when (block) {
        is MdBlock.Heading -> {
            val size = when (block.level) { 1 -> AppFonts.title; 2 -> AppFonts.subtitle; else -> AppFonts.body }
            Spans(block.spans, env, Modifier.semantics { heading() }, size, FontWeight.SemiBold)
        }
        is MdBlock.Paragraph -> Spans(block.spans, env)
        is MdBlock.Bullets -> Bullets(block, env)
        is MdBlock.Quote -> Row(Modifier.height(IntrinsicSize.Min)) {
            Box(Modifier.width(3.dp).fillMaxHeight().clip(RoundedCornerShape(2.dp)).background(AppColors.track))
            Blocks(block.blocks, env, Modifier.padding(start = AppDimens.space3))
        }
        is MdBlock.Code -> CodeBlock(block)
        is MdBlock.Table -> TableBlock(block, env)
        is MdBlock.Image ->
            if (env.showsImage(block.url)) AppImage(block.url, Modifier.fillMaxWidth().height(IMAGE_HEIGHT), ContentScale.Fit, RoundedCornerShape(AppDimens.radiusBlock), contentDescription = block.alt.ifEmpty { null }, retryable = true)
            else Spans(listOf(MdSpan(block.alt.ifEmpty { i18n("ui_markdown_image") }, link = block.url)), env)
        MdBlock.Rule -> AppDivider()
    }
}

@Composable
private fun Spans(spans: List<MdSpan>, env: MarkdownEnv, modifier: Modifier = Modifier, size: TextUnit = AppFonts.body, weight: FontWeight? = null, align: TextAlign? = null) {
    val text = remember(spans, env) { annotated(spans, env) }
    Text(text, modifier, style = TextStyle(fontSize = size, color = env.color, fontWeight = weight, lineHeight = size * LINE_HEIGHT), textAlign = align)
}

private fun annotated(spans: List<MdSpan>, env: MarkdownEnv): AnnotatedString = buildAnnotatedString {
    spans.forEach { s ->
        val style = SpanStyle(
            fontWeight = if (s.bold) FontWeight.Bold else null, fontStyle = if (s.italic) FontStyle.Italic else null,
            fontFamily = if (s.code) FontFamily.Monospace else null, background = if (s.code) env.codeBg else Color.Unspecified,
            textDecoration = if (s.strike) TextDecoration.LineThrough else null,
        )
        val url = s.link
        if (url == null) withStyle(style) { append(s.text) }
        else withLink(LinkAnnotation.Clickable(url, TextLinkStyles(style.copy(color = env.link)), LinkInteractionListener { env.onLink(url) })) { append(s.text) }
    }
}

@Composable
private fun Bullets(list: MdBlock.Bullets, env: MarkdownEnv) {
    Column(verticalArrangement = Arrangement.spacedBy(AppDimens.space1)) {
        list.items.forEachIndexed { i, item ->
            Row {
                val done = item.checked
                if (done != null) CheckMark(done) else Text(
                    list.start?.let { "${it + i}." } ?: "•", Modifier.padding(end = AppDimens.space2),
                    style = TextStyle(fontSize = AppFonts.body, color = AppColors.textSecondary, lineHeight = AppFonts.body * LINE_HEIGHT),
                )
                Blocks(item.blocks, env, Modifier.weight(1f), AppDimens.space1)
            }
        }
    }
}

/** 任务列表的勾选框，只表示状态，不能点 */
@Composable
private fun CheckMark(done: Boolean) = Box(
    Modifier.padding(end = AppDimens.space2).height((AppFonts.body.value * LINE_HEIGHT).dp).a11y(if (done) i18n("ui_markdown_done") else i18n("ui_markdown_todo")), Alignment.Center,
) {
    Box(Modifier.size(AppDimens.iconS).clip(RoundedCornerShape(4.dp)).background(if (done) AppColors.brand else AppColors.track), Alignment.Center) {
        if (done) AppIcon(AppIcons.CHECK, size = 12.dp, tint = AppColors.textOnBrand)
    }
}

/** 代码不换行，横向滚动；右上角整段复制 */
@Composable
private fun CodeBlock(code: MdBlock.Code) {
    val overlay = LocalOverlay.current
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(AppDimens.radiusBlock)).background(AppColors.subtleBg)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = AppDimens.space3), verticalAlignment = Alignment.CenterVertically) {
            Text(code.language, Modifier.weight(1f), color = AppColors.textSecondary, fontSize = AppFonts.tiny)
            Text(
                i18n("common_copy"),
                Modifier.throttleClick { Kit.core.system.copyToClipboard(code.text); overlay.toast(i18n("ui_copied")) }.padding(vertical = AppDimens.space3, horizontal = AppDimens.space2),
                color = AppColors.brand, fontSize = AppFonts.caption,
            )
        }
        SideScroll {
            Text(
                code.text, Modifier.padding(start = AppDimens.space3, end = AppDimens.space3, bottom = AppDimens.space3), softWrap = false,
                style = TextStyle(fontSize = AppFonts.caption, color = AppColors.textBody, fontFamily = FontFamily.Monospace, lineHeight = AppFonts.caption * LINE_HEIGHT),
            )
        }
    }
}

/** 列宽按每列最长的内容估算，放不下就整张表横向滚动，不压缩成一个字一行 */
@Composable
private fun TableBlock(table: MdBlock.Table, env: MarkdownEnv) {
    val scale = AppFonts.caption.value
    val wanted = remember(table, scale) {
        table.header.indices.map { c -> ((listOf(table.header[c]) + table.rows.map { it[c] }).maxOf { cell -> widthOf(cell) } * scale + 24).coerceIn(MIN_COLUMN, MAX_COLUMN) }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().clip(RoundedCornerShape(AppDimens.radiusBlock)).background(AppColors.subtleBg)) {
        // 有空余就按比例撑满
        val stretch = (maxWidth.value / wanted.sum()).coerceAtLeast(1f)
        val widths = wanted.map { (it * stretch).dp }
        val rows: @Composable () -> Unit = {
            Column {
                TableRow(table.header, table, widths, env, FontWeight.SemiBold)
                table.rows.forEach { row ->
                    AppDivider(Modifier.width((wanted.sum() * stretch).dp))
                    TableRow(row, table, widths, env, null)
                }
            }
        }
        if (stretch > 1f) rows() else SideScroll(rows)
    }
}

/** Kuikly 没有 horizontalScroll，用只有一项的 LazyRow */
@Composable
private fun SideScroll(content: @Composable () -> Unit) = LazyRow(Modifier.fillMaxWidth()) { item { content() } }

@Composable
private fun TableRow(cells: List<List<MdSpan>>, table: MdBlock.Table, widths: List<Dp>, env: MarkdownEnv, weight: FontWeight?) {
    Row {
        cells.forEachIndexed { c, spans ->
            val align = when (table.aligns[c]) { MdAlign.START -> TextAlign.Start; MdAlign.CENTER -> TextAlign.Center; MdAlign.END -> TextAlign.End }
            Spans(spans, env, Modifier.width(widths[c]).padding(horizontal = AppDimens.space3, vertical = AppDimens.space2), AppFonts.caption, weight, align)
        }
    }
}

/** 最长一行大约几个汉字宽 */
private fun widthOf(cell: List<MdSpan>): Float = cell.joinToString("") { it.text }.split('\n').maxOf { line -> line.fold(0f) { w, c -> w + if (c.code < 0x2E80) 0.6f else 1f } }

private const val LINE_HEIGHT = 1.5f
private const val MIN_COLUMN = 56f
private const val MAX_COLUMN = 220f
private val IMAGE_HEIGHT = 200.dp
