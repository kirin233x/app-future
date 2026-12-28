package com.carai.app.ui.order

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.i18n
import com.carai.app.core.result.onFailure
import com.carai.app.core.result.onSuccess
import com.carai.app.core.util.Formats
import com.carai.app.core.util.Ids
import com.carai.app.domain.order.CreateOrderUseCase
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.BodyText
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.BottomActionBar
import com.carai.app.uikit.components.CellGroup
import com.carai.app.uikit.components.ListItem
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.PriceText
import com.carai.app.uikit.components.SheetAction
import com.carai.app.uikit.components.StateView
import com.carai.app.uikit.components.rememberResource
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.util.rememberSafeScope
import com.carai.app.uikit.window.readablePadding
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page
import kotlinx.coroutines.launch

/** 确认订单。参数：直接购买传 id（商品）、spec、count；购物车结算传 cart（购物车里的行 id，逗号隔开）。显示的金额是估算，以服务端返回的订单为准 */
@Page(Pages.ORDER_CONFIRM)
internal class OrderConfirmPage : AppPage() {
    @Composable
    override fun Content() {
        val checkout = remember {
            val cart = params.optString("cart").split(",").filter { it.isNotEmpty() }
            if (cart.isNotEmpty()) graph.mall.checkout(cart)
            else graph.mall.buyNow(params.optString("id"), params.optString("spec"), params.optInt("count", 1).coerceIn(1, CreateOrderUseCase.MAX_COUNT))
        }
        val overlay = LocalOverlay.current
        val scope = rememberSafeScope()
        val lines = rememberResource(checkout) { checkout.lines() }
        // 默认用地址簿的第一条（默认地址）；选过之后以选择的为准
        val addresses = rememberResource(Unit) { graph.mall.addressRepository.list() }
        var picked by remember { mutableStateOf<String?>(null) }
        val address = addresses.value?.let { l -> l.firstOrNull { it.id == picked } ?: l.firstOrNull() }
        // null = 默认用减得最多的，空串 = 不使用
        val coupons = rememberResource(checkout) { checkout.coupons() }
        var couponId by remember { mutableStateOf<String?>(null) }
        val coupon = coupons.value?.let { l -> if (couponId == null) l.firstOrNull() else l.firstOrNull { it.coupon.id == couponId } }
        // 内容不变就不变：提交超时后再点一次不会重复下单；换了地址或优惠券是新的请求
        val requestId = remember(address?.recipient, coupon?.coupon?.id) { Ids.uuid() }
        var submitting by remember { mutableStateOf(false) }

        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(i18n("order_confirm_order"), topInset)
            Box(Modifier.weight(1f)) {
                StateView(lines.loadState, onRetry = lines::reload) {
                    val goods = lines.value ?: return@StateView
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = readablePadding(top = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(AppDimens.gap)) {
                        item {
                            CellGroup {
                                ListItem(
                                    address?.recipient?.run { "$name  $phone" } ?: if (addresses.error != null) i18n("order_address_load_failed") else i18n("order_add_delivery_address"),
                                    subtitle = address?.recipient?.address, icon = AppIcons.LOCATION,
                                    onClick = {
                                        if (addresses.error != null) addresses.reload() else scope.launch {
                                            val page = if (address == null) Pages.ADDRESS_EDIT else Pages.ADDRESSES
                                            Router.pushForResult<String>(page, mapOf("pick" to 1))?.let { picked = it }
                                            // 期间可能改过或删过地址
                                            addresses.reload()
                                        }
                                    },
                                )
                            }
                        }
                        item { AppCard { goods.forEach { OrderItemRow(it.imageUrl, it.title, it.spec, it.count, it.unitCents) } } }
                        item {
                            CellGroup {
                                ListItem(
                                    i18n("common_coupons"),
                                    when {
                                        coupons.error != null -> i18n("order_load_failed_tap_to_retry")
                                        coupon != null -> "-${Formats.price(coupon.discountCents)}"
                                        coupons.value == null -> i18n("order_loading")
                                        coupons.value.isNullOrEmpty() -> i18n("order_none_available")
                                        else -> i18n("order_not_used")
                                    },
                                    icon = AppIcons.COUPON,
                                    onClick = {
                                        val l = coupons.value.orEmpty()
                                        if (coupons.error != null) coupons.reload() else if (l.isNotEmpty()) scope.launch {
                                            val actions = l.map { SheetAction("${it.coupon.title}  -${Formats.price(it.discountCents)}", selected = it == coupon) } + SheetAction(i18n("order_no_coupon"), selected = coupon == null)
                                            val i = overlay.actionSheet(actions, i18n("order_choose_coupon"))
                                            if (i != null) couponId = l.getOrNull(i)?.coupon?.id.orEmpty()
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }
            BottomActionBar(bottomInset) {
                val goods = lines.value.orEmpty()
                BodyText(i18n("order_total"))
                PriceText(goods.sumOf { it.unitCents * it.count } - (coupon?.discountCents ?: 0), Modifier.weight(1f), points = goods.sumOf { it.points * it.count }.takeIf { it > 0 })
                // 券还没查完时不能提交，否则会按原价下单
                val couponsReady = coupons.value != null || coupons.error != null
                AppButton(i18n("order_place_order"), enabled = goods.isNotEmpty() && address != null && couponsReady, loading = submitting) {
                    val to = address?.recipient ?: return@AppButton
                    scope.launch {
                        submitting = true
                        val r = checkout.submit(requestId, to, coupon?.coupon?.id)
                        submitting = false
                        // 购物车里每种商品是一个订单
                        r.onSuccess { l -> l.singleOrNull()?.let { Router.replace(Pages.ORDER_DETAIL, mapOf("id" to it.id)) } ?: Router.replace(Pages.ORDERS) }
                            .onFailure { overlay.showError(it); lines.reload(); coupons.reload() }
                    }
                }
            }
        }
    }
}
