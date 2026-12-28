package com.carai.app.uikit.page

import androidx.compose.runtime.staticCompositionLocalOf
import com.carai.app.core.result.AppError

/**
 * 重新加载也没用、要先做点别的才能恢复的错误（如登录失效）。出错的占位显示 [title] 和 [actionText]，点了执行 [start]；
 * [awaitDone] 返回后自动重新加载，不管用户是从这里还是别处恢复的。
 */
class ErrorRecovery(val title: String, val actionText: String, val start: () -> Unit, val awaitDone: suspend () -> Unit)

/** 这个错误该怎么恢复，null = 直接重新加载。由 [BasePage.recoveryOf] 提供 */
val LocalErrorRecovery = staticCompositionLocalOf<(AppError) -> ErrorRecovery?> { { null } }
