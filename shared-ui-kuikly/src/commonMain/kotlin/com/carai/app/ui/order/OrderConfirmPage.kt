package com.carai.app.ui.order

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.tr
import com.carai.app.core.result.onFailure
import com.carai.app.core.result.onSuccess
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.BodyText
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.BottomActionBar
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.PriceText
import com.carai.app.uikit.components.StateView
import com.carai.app.uikit.components.rememberResource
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
import com.carai.app.core.util.Formats
import com.carai.app.core.util.Ids
import com.carai.app.uikit.components.SheetAction
import com.carai.app.domain.order.CreateOrderRequest
import com.carai.app.domain.order.CreateOrderUseCase
import com.carai.app.uikit.components.CellGroup
import com.carai.app.uikit.components.ListItem
import com.carai.app.uikit.icons.AppIcons

/** 确认订单。参数：id（商品）、spec、count。显示的金额是估算，以服务端返回的订单为准 */
@Page(Pages.ORDER_CONFIRM)
internal class OrderConfirmPage : AppPage() {
    @Composable
    override fun Content() {
        val id = params.optString("id")
        val spec = params.optString("spec")
        val count = params.optInt("count", 1).coerceIn(1, CreateOrderUseCase.MAX_COUNT)
        val overlay = LocalOverlay.current
        val scope = rememberSafeScope()
        val product = rememberResource(id) { graph.mall.mallRepository.product(id) }
        // 默认用地址簿的第一条（默认地址）；选过之后以选择的为准
        val addresses = rememberResource(Unit) { graph.mall.addressRepository.list() }
        var picked by remember { mutableStateOf<String?>(null) }
        val address = addresses.value?.let { l -> l.firstOrNull { it.id == picked } ?: l.firstOrNull() }
        // null = 默认用减得最多的，空串 = 不使用
        val coupons = rememberResource(id, count) { graph.mall.orderRepository.coupons(id, count) }
        var couponId by remember { mutableStateOf<String?>(null) }
        val coupon = coupons.value?.let { l -> if (couponId == null) l.firstOrNull() else l.firstOrNull { it.coupon.id == couponId } }
        // 内容不变就不变：提交超时后再点一次不会重复下单；换了地址或优惠券是新的请求
        val requestId = remember(address?.recipient, coupon?.coupon?.id) { Ids.uuid() }
        var submitting by remember { mutableStateOf(false) }

        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(tr("确认订单", "Confirm order"), topInset)
            Box(Modifier.weight(1f)) {
                StateView(product.loadState, onRetry = product::reload) {
                    val p = product.value ?: return@StateView
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = readablePadding(top = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(AppDimens.gap)) {
                        item {
                            CellGroup {
                                ListItem(
                                    address?.recipient?.run { "$name  $phone" } ?: if (addresses.error != null) tr("地址加载失败，点击重试", "Couldn't load addresses. Tap to retry.") else tr("添加收货地址", "Add a delivery address"),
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
                        item { AppCard { OrderItemRow(p.imageUrl, p.title, spec, count, p.priceCents) } }
                        item {
                            CellGroup {
                                ListItem(
                                    tr("优惠券", "Coupons"),
                                    when {
                                        coupons.error != null -> tr("加载失败，点击重试", "Couldn't load. Tap to retry.")
                                        coupon != null -> "-${Formats.price(coupon.discountCents)}"
                                        coupons.value == null -> tr("查询中", "Loading")
                                        coupons.value.isNullOrEmpty() -> tr("暂无可用", "None available")
                                        else -> tr("不使用", "Not used")
                                    },
                                    icon = AppIcons.COUPON,
                                    onClick = {
                                        val l = coupons.value.orEmpty()
                                        if (coupons.error != null) coupons.reload() else if (l.isNotEmpty()) scope.launch {
                                            val actions = l.map { SheetAction("${it.coupon.title}  -${Formats.price(it.discountCents)}", selected = it == coupon) } + SheetAction(tr("不使用优惠券", "Don't use a coupon"), selected = coupon == null)
                                            val i = overlay.actionSheet(actions, tr("选择优惠券", "Choose a coupon"))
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
                val p = product.value
                BodyText(tr("合计", "Total"))
                PriceText((p?.priceCents ?: 0) * count - (coupon?.discountCents ?: 0), Modifier.weight(1f), points = p?.points?.let { it * count })
                // 券还没查完时不能提交，否则会按原价下单
                val couponsReady = coupons.value != null || coupons.error != null
                AppButton(tr("提交订单", "Place order"), enabled = p != null && address != null && couponsReady, loading = submitting) {
                    val to = address?.recipient ?: return@AppButton
                    scope.launch {
                        submitting = true
                        val r = graph.mall.createOrder(CreateOrderRequest(requestId, id, spec, count, to, coupon?.coupon?.id))
                        submitting = false
                        r.onSuccess { Router.replace(Pages.ORDER_DETAIL, mapOf("id" to it.id)) }.onFailure { overlay.toast(it.userMessage); coupons.reload() }
                    }
                }
            }
        }
    }
}
