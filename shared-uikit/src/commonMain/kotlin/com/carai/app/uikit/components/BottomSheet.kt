package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import com.carai.app.uikit.theme.AppColors
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.ColumnScope
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.material3.ModalBottomSheet
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.unit.dp

/**
 * 底部面板（半模态）。所有从底部弹出的内容都用它，不直接用 material3 的 ModalBottomSheet。
 * 组件要一直留在组合里、用 [visible] 控制显隐，这样关闭时才有退场动画。
 */
@Composable
fun AppBottomSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    bottomInset: Float = 0f,
    containerColor: Color = AppColors.cardBg,
    content: @Composable ColumnScope.() -> Unit,
) {
    ModalBottomSheet(visible = visible, onDismissRequest = onDismiss, modifier = modifier, containerColor = containerColor) {
        if (title != null) SectionHeader(title)
        content()
        Box(Modifier.height(bottomInset.dp))
    }
}
