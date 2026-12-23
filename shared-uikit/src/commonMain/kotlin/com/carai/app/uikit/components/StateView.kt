package com.carai.app.uikit.components

import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.icons.IconData
import androidx.compose.runtime.Composable
import com.carai.app.core.result.AppError
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppFonts
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.material3.CircularProgressIndicator
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.style.TextAlign
import com.tencent.kuikly.compose.ui.unit.dp

/** 页面 / 区块的加载状态 */
sealed interface LoadState {
    data object Loading : LoadState
    data class Empty(val text: String = "暂无内容") : LoadState
    data class Error(val error: AppError) : LoadState
    data object Content : LoadState
}

/**
 * 加载 / 空 / 错误占位；[LoadState.Content] 时显示 [content]。
 * ```
 * StateView(state, onRetry = { load() }) { List(...) }
 * ```
 */
@Composable
fun StateView(state: LoadState, modifier: Modifier = Modifier, onRetry: (() -> Unit)? = null, content: @Composable () -> Unit) {
    when (state) {
        LoadState.Content -> content()
        LoadState.Loading -> LoadingView(modifier)
        is LoadState.Empty -> EmptyView(state.text, modifier)
        is LoadState.Error -> ErrorView(state.error.userMessage, modifier, onRetry)
    }
}

@Composable
fun LoadingView(modifier: Modifier = Modifier, text: String? = null) {
    Column(modifier.fillMaxWidth().padding(vertical = 48.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        CircularProgressIndicator(Modifier.size(28.dp), color = AppColors.brand, strokeWidth = 2.5.dp)
        if (text != null) Text(text, style = TextStyle(fontSize = AppFonts.caption, color = AppColors.textSecondary))
    }
}

@Composable
fun EmptyView(text: String = "暂无内容", modifier: Modifier = Modifier, icon: IconData = AppIcons.EMPTY, action: (@Composable () -> Unit)? = null) {
    Column(modifier.fillMaxWidth().padding(vertical = 56.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        AppIcon(icon, size = 48.dp, tint = AppColors.disabled)
        Text(text, style = TextStyle(fontSize = AppFonts.body, color = AppColors.textSecondary, textAlign = TextAlign.Center))
        action?.invoke()
    }
}

@Composable
fun ErrorView(message: String, modifier: Modifier = Modifier, onRetry: (() -> Unit)? = null) {
    EmptyView(message, modifier, icon = AppIcons.ERROR) {
        if (onRetry != null) Box(Modifier.width(120.dp)) { AppButton("重试", Modifier.fillMaxWidth(), variant = ButtonVariant.Secondary, onClick = onRetry) }
    }
}
