package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import com.carai.app.core.i18n.i18n
import com.carai.app.core.perf.PageOutcome
import com.carai.app.core.result.AppError
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.icons.IconData
import com.carai.app.uikit.page.ErrorRecovery
import com.carai.app.uikit.page.LocalErrorRecovery
import com.carai.app.uikit.page.ReportPageLoad
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.unit.dp

/** 页面 / 区块的加载状态 */
sealed interface LoadState {
    data object Loading : LoadState
    data class Empty(val text: String = i18n("ui_empty")) : LoadState
    data class Error(val error: AppError) : LoadState
    data object Content : LoadState

    companion object {
        /** 有内容就显示内容，没有内容才显示错误或加载中：刷新失败不清空页面 */
        fun of(value: Any?, error: AppError?): LoadState = when {
            value != null -> Content
            error != null -> Error(error)
            else -> Loading
        }
    }
}

/**
 * 加载 / 空 / 错误占位；[LoadState.Content] 时显示 [content]。错误类型自动对应断网、无权限等画面。
 * ```
 * StateView(state, onRetry = { load() }, loading = { SkeletonList() }) { List(...) }
 * ```
 * @param loading 自定义加载态，通常传骨架屏；默认转圈
 */
@Composable
fun StateView(
    state: LoadState,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null,
    loading: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    ReportPageLoad(
        when (state) {
            LoadState.Loading -> null
            LoadState.Content -> PageOutcome.CONTENT
            is LoadState.Empty -> PageOutcome.EMPTY
            is LoadState.Error -> PageOutcome.ERROR
        },
    )
    when (state) {
        LoadState.Content -> content()
        LoadState.Loading -> if (loading != null) loading() else LoadingView(modifier)
        is LoadState.Empty -> EmptyView(state.text, modifier)
        is LoadState.Error -> ErrorView(state.error, modifier, onRetry)
    }
}

/** 转圈占位，[text] 说明在等什么 */
@Composable
fun LoadingView(modifier: Modifier = Modifier, text: String? = null) {
    Column(
        modifier.fillMaxWidth().padding(vertical = 48.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(AppDimens.space3, Alignment.CenterVertically),
    ) {
        AppSpinner(size = 28.dp)
        if (text != null) Text(text, style = TextStyle(fontSize = AppFonts.caption, color = AppColors.textSecondary))
    }
}

/** 空占位；[action] 是下方的引导操作（如「去发布」按钮） */
@Composable
fun EmptyView(text: String = i18n("ui_empty"), modifier: Modifier = Modifier, icon: IconData = AppIcons.EMPTY, action: (@Composable () -> Unit)? = null) =
    ExceptionView(ExceptionType.EMPTY, modifier, title = text, icon = icon, extra = action)

/** 按错误类型显示断网、无权限等画面。登录失效时按钮是「去登录」，登录后自动重新加载，见 [ErrorRecovery] */
@Composable
fun ErrorView(error: AppError, modifier: Modifier = Modifier, onRetry: (() -> Unit)? = null) {
    val recoveryOf = LocalErrorRecovery.current
    val recovery = remember(error) { recoveryOf(error) }
    if (recovery != null) {
        val retry by rememberUpdatedState(onRetry)
        LaunchedEffect(recovery) { recovery.awaitDone(); retry?.invoke() }
        ExceptionView(ExceptionType.NO_PERMISSION, modifier, title = recovery.title, description = error.userMessage, actionText = recovery.actionText, onAction = recovery.start)
        return
    }
    val type = error.exceptionType()
    ExceptionView(type, modifier, description = if (type == ExceptionType.NO_NETWORK) type.description else error.userMessage, actionText = i18n("ui_reload"), onAction = onRetry)
}

/** 只有一句错误文案时用；有 AppError 时用上面那个，画面更具体 */
@Composable
fun ErrorView(message: String, modifier: Modifier = Modifier, onRetry: (() -> Unit)? = null) =
    ExceptionView(ExceptionType.ERROR, modifier, description = message, actionText = i18n("ui_reload"), onAction = onRetry)
