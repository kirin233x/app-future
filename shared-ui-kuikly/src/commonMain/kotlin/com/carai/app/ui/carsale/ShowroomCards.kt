package com.carai.app.ui.carsale

import androidx.compose.runtime.Composable
import com.carai.app.core.i18n.i18n
import com.carai.app.domain.carsale.SaleBenefit
import com.carai.app.domain.carsale.SaleModel
import com.carai.app.ui.common.HintText
import com.carai.app.ui.common.TitleText
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppDivider
import com.carai.app.uikit.components.AppImage
import com.carai.app.uikit.components.Text
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.page.Kit
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.a11y
import com.carai.app.uikit.util.throttleClick
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.aspectRatio
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.foundation.shape.CircleShape
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.text.SpanStyle
import com.tencent.kuikly.compose.ui.text.buildAnnotatedString
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.text.withStyle
import com.tencent.kuikly.compose.ui.unit.dp

@Composable
internal fun Advisor(phone: String) {
    AppCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
            Box(Modifier.size(48.dp).background(AppColors.subtleBg, CircleShape), contentAlignment = Alignment.Center) { AppIcon(AppIcons.HEADSET, size = AppDimens.iconL) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                TitleText(i18n("car_sale_advisor_title"))
                HintText(i18n("car_sale_advisor_hint"), maxLines = 2)
            }
            Column(Modifier.a11y(i18n("car_sale_call")).throttleClick { Kit.core.system.dial(phone) }.padding(AppDimens.space1), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                AppIcon(AppIcons.PHONE, size = AppDimens.iconL)
                Text(i18n("car_sale_call"), color = AppColors.textSecondary, fontSize = AppFonts.tiny)
            }
        }
    }
}

@Composable
internal fun Benefits(model: SaleModel) {
    AppCard {
        Text(i18n("car_sale_limited"), color = AppColors.textPrimary, fontSize = AppFonts.title * 1.1f, fontWeight = FontWeight.SemiBold)
        if (model.benefitPeriod.isNotEmpty()) HintText(model.benefitPeriod, Modifier.padding(top = 2.dp, bottom = AppDimens.space2))
        model.benefits.forEachIndexed { i, b -> AppDivider(); BenefitRow(i + 1, b) }
    }
}

@Composable
private fun BenefitRow(index: Int, benefit: SaleBenefit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        HintText(index.toString().padStart(2, '0'), Modifier.width(32.dp))
        // 大小字放在同一个 Text 里才能对齐
        Text(
            buildAnnotatedString {
                append(benefit.text)
                if (benefit.amount.isNotEmpty()) withStyle(SpanStyle(fontSize = AppFonts.title * 1.15f, fontWeight = FontWeight.Bold)) { append("  ${benefit.amount} ") }
                append(benefit.suffix)
            },
            Modifier.weight(1f), color = AppColors.textPrimary, fontSize = AppFonts.body,
        )
    }
}

@Composable
internal fun Features(model: SaleModel) {
    Column(verticalArrangement = Arrangement.spacedBy(AppDimens.gap)) {
        model.features.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppDimens.gap)) {
                pair.forEach { f ->
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(AppDimens.radiusCard)).background(AppColors.cardBg)) {
                        AppImage(f.imageUrl, Modifier.fillMaxWidth().aspectRatio(1.5f))
                        Column(Modifier.padding(horizontal = 14.dp, vertical = AppDimens.space3), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            TitleText(f.title)
                            HintText(f.hint, maxLines = 2)
                        }
                    }
                }
                if (pair.size == 1) Box(Modifier.weight(1f))
            }
        }
    }
}
