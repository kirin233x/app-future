package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.carai.app.core.i18n.i18n
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.icons.IconData
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.theme.AppMotion
import com.carai.app.uikit.util.a11y
import com.tencent.kuikly.compose.animation.core.animateFloatAsState
import com.tencent.kuikly.compose.animation.core.tween
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.clickable
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.graphics.graphicsLayer
import com.tencent.kuikly.compose.ui.layout.Layout
import com.tencent.kuikly.compose.ui.semantics.Role
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.text.style.TextOverflow
import com.tencent.kuikly.compose.ui.unit.dp
import kotlin.math.roundToInt

/** 树节点。[icon] 不传时，有子节点显示文件夹、叶子显示文件 */
class TreeNode(val key: String, val title: String, val children: List<TreeNode> = emptyList(), val icon: IconData? = null, val value: String = "")

/**
 * 树形视图（组织架构、车机目录、配件分类）。展开的节点由外部持有；点有子节点的行展开 / 收起，点叶子回调 [onSelect]。
 * 不是懒加载，适合几百个节点以内；更大的数据按层级分页跳转。
 * ```
 * TreeView(nodes, expanded, { expanded = it }, selectedKey) { selectedKey = it.key }
 * ```
 */
@Composable
fun TreeView(
    nodes: List<TreeNode>,
    expanded: Set<String>,
    onExpandedChange: (Set<String>) -> Unit,
    selectedKey: String? = null,
    modifier: Modifier = Modifier,
    onSelect: (TreeNode) -> Unit,
) {
    Column(modifier.fillMaxWidth()) {
        nodes.forEach { TreeBranch(it, 0, expanded, onExpandedChange, selectedKey, onSelect) }
    }
}

@Composable
private fun TreeBranch(node: TreeNode, depth: Int, expanded: Set<String>, onExpandedChange: (Set<String>) -> Unit, selectedKey: String?, onSelect: (TreeNode) -> Unit) {
    val isOpen = node.key in expanded
    val folder = node.children.isNotEmpty()
    val selected = node.key == selectedKey
    Row(
        Modifier.fillMaxWidth().height(AppDimens.touchTarget).clip(RoundedCornerShape(AppDimens.radiusSmall)).background(if (selected) AppColors.brandSoft else Color.Transparent)
            .a11y(selected = selected, state = if (!folder) null else if (isOpen) i18n("ui_expanded") else i18n("ui_collapsed")).clickable(role = Role.Button) { if (folder) onExpandedChange(if (isOpen) expanded - node.key else expanded + node.key) else onSelect(node) }
            .padding(start = AppDimens.space1 + AppDimens.space5 * depth, end = AppDimens.space2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val turn = animateFloatAsState(if (isOpen) 90f else 0f, tween(AppMotion.NORMAL, easing = AppMotion.standard))
        // 叶子也占箭头的位置，同级文字左对齐
        Box(Modifier.size(AppDimens.iconS)) {
            if (folder) AppIcon(AppIcons.ARROW_RIGHT, Modifier.graphicsLayer { rotationZ = turn.value }, size = AppDimens.iconS, tint = AppColors.textSecondary)
        }
        val tint = if (selected) AppColors.brand else if (folder) AppColors.warning else AppColors.textSecondary
        AppIcon(node.icon ?: if (folder) AppIcons.FOLDER else AppIcons.FILE, Modifier.padding(horizontal = AppDimens.space2), tint = tint, filled = folder && node.icon == null)
        Text(node.title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = TextStyle(fontSize = AppFonts.body, color = if (selected) AppColors.brand else AppColors.textPrimary, fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal))
        val hint = node.value.ifEmpty { if (folder) "${node.children.size}" else "" }
        if (hint.isNotEmpty()) Text(hint, style = TextStyle(fontSize = AppFonts.caption, color = AppColors.textSecondary))
    }
    if (folder) Reveal(isOpen) { node.children.forEach { TreeBranch(it, depth + 1, expanded, onExpandedChange, selectedKey, onSelect) } }
}

/** 高度从 0 展开；收起动画结束后才移除内容，没展开过的子树不组合 */
@Composable
private fun Reveal(visible: Boolean, content: @Composable () -> Unit) {
    val open = animateFloatAsState(if (visible) 1f else 0f, tween(AppMotion.NORMAL, easing = AppMotion.standard))
    val present by remember { derivedStateOf { open.value > 0f } }
    if (!visible && !present) return
    Layout({ Column { content() } }, Modifier.clip(RoundedCornerShape(0.dp)).graphicsLayer { alpha = open.value; clip = true }) { m, c ->
        val p = m[0].measure(c.copy(minHeight = 0))
        layout(p.width, (p.height * open.value).roundToInt()) { p.place(0, 0) }
    }
}
