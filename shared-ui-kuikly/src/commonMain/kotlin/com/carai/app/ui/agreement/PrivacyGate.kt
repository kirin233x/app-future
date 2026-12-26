package com.carai.app.ui.agreement

import androidx.compose.runtime.Composable
import com.carai.app.core.i18n.tr
import com.carai.app.domain.AppGraph
import com.carai.app.domain.agreement.Agreement
import com.carai.app.domain.agreement.Agreements
import com.carai.app.ui.common.BodyText
import com.carai.app.ui.common.TitleText
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.throttleClick
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.dp

/** 首次启动的隐私授权：主页由宿主直接打开、不经过路由，所以在主页内容前单独拦一道 */
@Composable
internal fun PrivacyGate(graph: AppGraph, topInset: Float, bottomInset: Float) {
    val overlay = LocalOverlay.current
    val privacy = Agreements.PRIVACY
    Column(
        Modifier.fillMaxSize().background(AppColors.cardBg).padding(start = 28.dp, end = 28.dp, top = (topInset + 72).dp, bottom = (bottomInset + 24).dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("CarAI", style = TextStyle(fontSize = AppFonts.title, color = AppColors.brand, fontWeight = FontWeight.Bold))
        TitleText(tr("服务协议与隐私保护", "Terms and privacy"))
        BodyText(privacy.summary)
        AgreementLink(privacy)
        Box(Modifier.weight(1f))
        AppButton(tr("同意并继续", "Agree and continue"), Modifier.fillMaxWidth()) { graph.agreements.accept(privacy) }
        AppButton(tr("暂不同意", "Not now"), Modifier.fillMaxWidth(), variant = ButtonVariant.Secondary) { overlay.toast(tr("需要同意后才能使用 CarAI", "You need to agree before using CarAI")) }
    }
}

@Composable
internal fun AgreementLink(agreement: Agreement) {
    Text(
        tr("《${agreement.title}》", agreement.title),
        Modifier.throttleClick { Router.push(Pages.AGREEMENT, mapOf("id" to agreement.id, "view" to 1)) },
        style = TextStyle(fontSize = AppFonts.body, color = AppColors.brand),
    )
}
