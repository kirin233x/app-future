package com.carai.app.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.carai.app.core.i18n.i18n
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.errorOrNull
import com.carai.app.domain.AppGraph
import com.carai.app.domain.verify.SensitiveAction
import com.carai.app.domain.verify.Verification
import com.carai.app.domain.verify.VerifyTicket
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.OverlayController
import com.carai.app.uikit.components.PromptSpec

/**
 * 敏感操作前验证本人，挂起到用户完成。返回 null 表示没通过（用户取消或失败，已经提示过）：
 * ```
 * val verify = rememberVerify(graph)
 * scope.launch {
 *     val ticket = verify(SensitiveAction.UNBIND_VEHICLE) ?: return@launch
 *     repository.unbind(vin, ticket.headers)
 * }
 * ```
 * 前提是已登录。
 */
@Composable
internal fun rememberVerify(graph: AppGraph): suspend (SensitiveAction) -> VerifyTicket? {
    val overlay = LocalOverlay.current
    return remember(graph, overlay) { VerifyFlow(graph, overlay)::run }
}

private class VerifyFlow(private val graph: AppGraph, private val overlay: OverlayController) {
    private val verifier = graph.verifier

    suspend fun run(action: SensitiveAction): VerifyTicket? {
        val verification = when (val r = overlay.withLoading { verifier.start(action) }) {
            is AppResult.Success -> r.value
            is AppResult.Failure -> { overlay.showError(r.error); return null }
        }
        if (verifier.isEnabled && action != SensitiveAction.ENABLE_BIOMETRIC) {
            when (val r = verifier.byBiometric(action, verification, i18n("common_verify_title"))) {
                is AppResult.Success -> return r.value
                // 用户自己取消就是不想做了；其他情况改用短信
                is AppResult.Failure -> if (r.error is AppError.Cancelled) return null else overlay.showError(r.error)
            }
        }
        val ticket = bySms(verification) ?: return null
        // 账号马上就没了，不用再问要不要开通指纹
        val offer = action != SensitiveAction.DELETE_ACCOUNT
        if (action == SensitiveAction.ENABLE_BIOMETRIC || offer && shouldOffer()) enable(verification)
        return ticket
    }

    private suspend fun bySms(verification: Verification): VerifyTicket? {
        overlay.withLoading { verifier.sendSms(verification) }.errorOrNull()?.let { overlay.showError(it); return null }
        while (true) {
            val code = overlay.prompt(
                PromptSpec(i18n("common_verify_title"), i18n("common_verify_sms_sent", verification.phone), placeholder = i18n("common_verify_code"), maxLength = 6),
            ) ?: return null
            when (val r = overlay.withLoading { verifier.bySms(verification, code) }) {
                is AppResult.Success -> return r.value
                is AppResult.Failure -> overlay.showError(r.error)
            }
        }
    }

    private suspend fun shouldOffer(): Boolean =
        !verifier.isEnabled && graph.core.biometric.availability().available &&
            overlay.confirm(i18n("common_verify_enable"), i18n("common_verify_enable_hint"), i18n("common_verify_enable_button"), i18n("common_verify_later"))

    /** 开通失败不影响这次操作 */
    private suspend fun enable(verification: Verification) {
        val error = overlay.withLoading { verifier.enable(verification) }.errorOrNull()
        overlay.toast(error?.userMessage ?: i18n("common_verify_enabled"))
    }
}
