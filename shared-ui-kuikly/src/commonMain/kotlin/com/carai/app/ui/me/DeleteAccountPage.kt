package com.carai.app.ui.me

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.i18n
import com.carai.app.core.result.onFailure
import com.carai.app.core.result.onSuccess
import com.carai.app.domain.verify.SensitiveAction
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.BodyText
import com.carai.app.ui.common.rememberVerify
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppCheckbox
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.BottomActionBar
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.util.rememberSafeScope
import com.carai.app.uikit.window.readablePadding
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page
import kotlinx.coroutines.launch

/** 注销账号：说明后果 → 勾选 → 再次确认 → 验证本人 */
@Page(Pages.DELETE_ACCOUNT)
internal class DeleteAccountPage : AppPage() {
    @Composable
    override fun Content() {
        val overlay = LocalOverlay.current
        val scope = rememberSafeScope()
        val verify = rememberVerify(graph)
        var agreed by remember { mutableStateOf(false) }
        // 后果的说明上线前由法务和运营确认
        val consequences = listOf(
            i18n("me_delete_account_vehicles"), i18n("me_delete_account_assets"), i18n("me_delete_account_content"),
            i18n("me_delete_account_local"), i18n("me_delete_account_orders"),
        )
        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(i18n("me_delete_account"), topInset)
            LazyColumn(Modifier.weight(1f), contentPadding = readablePadding(top = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(AppDimens.gap)) {
                item { AppCard(i18n("me_delete_account_title")) { consequences.forEach { BodyText("· $it") } } }
                item { AppCheckbox(agreed, { agreed = it }, label = i18n("me_delete_account_agree")) }
            }
            BottomActionBar(bottomInset) {
                AppButton(i18n("me_delete_account"), Modifier.fillMaxWidth(), variant = ButtonVariant.Danger, enabled = agreed) {
                    scope.launch {
                        if (!overlay.confirm(i18n("me_delete_account_confirm"), i18n("me_delete_account_confirm_hint"), confirmText = i18n("me_delete_account_button"), destructive = true)) return@launch
                        val ticket = verify(SensitiveAction.DELETE_ACCOUNT) ?: return@launch
                        overlay.withLoading { graph.deleteAccount(ticket) }
                            .onSuccess { overlay.toast(i18n("me_delete_account_done")); Router.toMain() }
                            .onFailure { overlay.showError(it) }
                    }
                }
            }
        }
    }
}
