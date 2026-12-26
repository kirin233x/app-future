package com.carai.app.ui.benefit

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import com.carai.app.core.i18n.i18n
import com.carai.app.core.paging.Paginator
import com.carai.app.core.time.DateTimes
import com.carai.app.core.util.Formats
import com.carai.app.domain.benefit.Coupon
import com.carai.app.domain.benefit.CouponStatus
import com.carai.app.domain.web.WebScenes
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.BodyText
import com.carai.app.ui.common.HintText
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.ButtonSize
import com.carai.app.uikit.components.PagingList
import com.carai.app.uikit.components.TabPager
import com.carai.app.uikit.router.rememberLinkOpener
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.rememberSafeScope
import com.carai.app.uikit.window.readablePadding
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page

/** 优惠券：可使用 / 已使用 / 已过期 */
@Page(Pages.COUPONS)
internal class CouponsPage : AppPage() {
    @Composable
    override fun Content() {
        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(i18n("common_coupons"), topInset)
            TabPager(TABS.map { it.title }, Modifier.weight(1f)) { CouponList(TABS[it]) }
        }
    }

    @Composable
    private fun CouponList(status: CouponStatus) {
        val scope = rememberSafeScope()
        val list = remember { Paginator<Coupon>(scope, keyOf = { it.id }) { cursor, size -> graph.mall.benefitRepository.coupons(status, cursor, size) } }
        LaunchedEffect(Unit) { list.refresh() }
        PagingList(list, Modifier.fillMaxSize(), key = { it.id }, contentPadding = readablePadding(top = 12.dp, bottom = (bottomInset + 16).dp), verticalSpacing = 12.dp, emptyText = i18n("benefit_no_coupons")) { CouponRow(it) }
    }

    @Composable
    private fun CouponRow(c: Coupon) {
        val open = rememberLinkOpener(WebScenes.ACTIVITY.id)
        val usable = c.status == CouponStatus.USABLE
        val soon = c.expiresSoon(graph.clock.nowMillis())
        AppCard {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
                Column(Modifier.width(88.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(Formats.price(c.amountCents), color = if (usable) AppColors.danger else AppColors.textSecondary, fontSize = AppFonts.title * 1.2f, fontWeight = FontWeight.Bold)
                    HintText(if (c.minSpendCents > 0) i18n("benefit_min_spend", Formats.price(c.minSpendCents, symbol = "")) else i18n("benefit_no_minimum"), maxLines = 1)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppDimens.space1)) {
                    BodyText(c.title, maxLines = 1)
                    if (c.scope.isNotEmpty()) HintText(c.scope, maxLines = 1)
                    HintText((if (soon) i18n("benefit_expiring_soon") else i18n("benefit_valid_until")) + DateTimes.format(DateTimes.fromMillis(c.expiresAtMillis)).take(DATE_LENGTH), maxLines = 2)
                }
                if (usable && c.link.isNotEmpty()) AppButton(i18n("benefit_use"), size = ButtonSize.Small) { open(c.link) }
            }
        }
    }

    private companion object {
        val TABS = listOf(CouponStatus.USABLE, CouponStatus.USED, CouponStatus.EXPIRED)
        const val DATE_LENGTH = 10 // yyyy-MM-dd
    }
}
