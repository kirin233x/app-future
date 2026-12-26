package com.carai.app.ui.agreement

import androidx.compose.runtime.Composable
import com.carai.app.core.i18n.i18n
import com.carai.app.domain.agreement.Agreements
import com.carai.app.domain.router.LoginRequired
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.BodyText
import com.carai.app.ui.common.HintText
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.BottomActionBar
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.EmptyView
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.window.readablePadding
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page

/**
 * 协议页，同时是 AgreementRequired 的「前置条件页」：同意后 [finishAndResume] 继续打开原目标页。
 * 参数：`id` 协议 id；`view=1` 只读查看。
 */
@Page(Pages.AGREEMENT)
internal class AgreementPage : AppPage() {
    @Composable
    override fun Content() {
        val agreement = Agreements.of(params.optString("id"))
        val readOnly = params.optString("view") == "1"
        Column(Modifier.fillMaxSize().background(AppColors.cardBg)) {
            AppTopBar(agreement?.title ?: i18n("agreement_agreement"), topInset)
            if (agreement == null) {
                EmptyView(i18n("agreement_agreement_not_found"))
                return@Column
            }
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = readablePadding(horizontal = 20.dp, top = 20.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item { HintText(i18n("agreement_version", agreement.version)) }
                item { BodyText(agreement.summary) }
                item { BodyText(agreement.content) }
            }
            if (!readOnly) {
                BottomActionBar(bottomInset) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        AppButton(i18n("agreement_decline"), Modifier.weight(1f), variant = ButtonVariant.Secondary) { Router.back() }
                        AppButton(i18n("agreement_agree_and_continue"), Modifier.weight(1f)) {
                            // 按账号记录的协议需要登录态；极端情况下（停留期间登录失效）先去登录
                            if (graph.agreements.accept(agreement)) finishAndResume() else Router.ensure(LoginRequired)
                        }
                    }
                }
            }
        }
    }
}
