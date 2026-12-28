package com.carai.app.ui.mall

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.carai.app.core.i18n.i18n
import com.carai.app.core.result.onFailure
import com.carai.app.domain.mall.CartItem
import com.carai.app.domain.mall.CartUiState
import com.carai.app.domain.mall.CartViewModel
import com.carai.app.domain.order.CreateOrderUseCase
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.BodyText
import com.carai.app.ui.common.HintText
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppCheckbox
import com.carai.app.uikit.components.AppImage
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.BottomActionBar
import com.carai.app.uikit.components.ButtonSize
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.EmptyView
import com.carai.app.uikit.components.LoadState
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.PriceText
import com.carai.app.uikit.components.StateView
import com.carai.app.uikit.components.Stepper
import com.carai.app.uikit.components.SwipeAction
import com.carai.app.uikit.components.SwipeActionGroup
import com.carai.app.uikit.components.SwipeActionItem
import com.carai.app.uikit.components.TopBarAction
import com.carai.app.uikit.components.rememberSwipeActionGroup
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.a11y
import com.carai.app.uikit.util.plainClick
import com.carai.app.uikit.util.rememberSafeScope
import com.carai.app.uikit.util.rememberViewModel
import com.carai.app.uikit.window.readablePadding
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.foundation.lazy.items
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.alpha
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page
import kotlinx.coroutines.launch

/** 购物车：勾选、改数量、删除、结算 */
@Page(Pages.CART)
internal class CartPage : AppPage() {
    @Composable
    override fun Content() {
        val overlay = LocalOverlay.current
        val scope = rememberSafeScope()
        val vm = rememberViewModel { scope -> graph.mall.cartViewModel(scope) }
        val state by vm.state.collectAsState()
        val swipe = rememberSwipeActionGroup()
        fun delete(ids: Set<String>) = scope.launch {
            if (!overlay.confirm(i18n("mall_confirm_remove", ids.size), confirmText = i18n("common_delete"), destructive = true)) return@launch
            overlay.withLoading { vm.remove(ids) }.onFailure { overlay.showError(it) }
        }

        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            // 左滑不容易发现，读屏也用不了，所以选中的还能在这里删
            AppTopBar(i18n("mall_cart"), topInset, actions = if (state.selected.isEmpty()) emptyList() else listOf(TopBarAction(i18n("mall_remove_selected"), AppIcons.DELETE) { delete(state.selected) }))
            Box(Modifier.weight(1f)) {
                StateView(LoadState.of(state.items, state.error), onRetry = vm::load) {
                    val items = state.items.orEmpty()
                    if (items.isEmpty()) EmptyView(i18n("mall_cart_empty"), icon = AppIcons.CART) { AppButton(i18n("common_browse_shop"), Modifier.width(180.dp)) { Router.toMain("mall") } }
                    else LazyColumn(Modifier.fillMaxSize(), contentPadding = readablePadding(top = 12.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(AppDimens.gap)) {
                        items(items, key = { it.id }) { CartRow(vm, it, it.id in state.selected, swipe) { delete(setOf(it.id)) } }
                    }
                }
            }
            if (!state.items.isNullOrEmpty()) CheckoutBar(vm, state)
        }
    }

    @Composable
    private fun CheckoutBar(vm: CartViewModel, state: CartUiState) = BottomActionBar(bottomInset) {
        AppCheckbox(state.allSelected, { vm.toggleAll() }, label = i18n("mall_select_all"), indeterminate = state.selected.isNotEmpty() && !state.allSelected, enabled = state.items.orEmpty().any { it.available }, round = true)
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End) { PriceText(state.totalCents, points = state.totalPoints.takeIf { it > 0 }) }
        AppButton(i18n("mall_checkout", state.selected.size), enabled = state.canCheckout) { Router.push(Pages.ORDER_CONFIRM, mapOf("cart" to state.selected.joinToString(","))) }
    }
}

@Composable
private fun CartRow(vm: CartViewModel, item: CartItem, selected: Boolean, group: SwipeActionGroup, onDelete: () -> Unit) {
    val overlay = LocalOverlay.current
    val scope = rememberSafeScope()
    val dimmed = Modifier.alpha(if (item.available) 1f else 0.4f)
    Box(Modifier.clip(RoundedCornerShape(AppDimens.radiusCard))) {
        SwipeAction(item.id, group, listOf(SwipeActionItem(i18n("common_delete"), AppColors.danger, onClick = onDelete))) {
            Row(Modifier.fillMaxWidth().background(AppColors.cardBg).padding(AppDimens.space3), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
                AppCheckbox(selected, { vm.toggle(item.id) }, Modifier.a11y(i18n("mall_select_item", item.title)), enabled = item.available, round = true)
                AppImage(item.imageUrl, dimmed.a11y(item.title).plainClick { Router.push(Pages.PRODUCT_DETAIL, mapOf("id" to item.productId)) }.size(80.dp).clip(RoundedCornerShape(AppDimens.radiusBlock)))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppDimens.space1)) {
                    BodyText(item.title, dimmed, maxLines = 2)
                    HintText(if (item.available) item.spec else i18n("mall_cart_unavailable"), maxLines = 1)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PriceText(item.unitCents, dimmed.weight(1f), points = item.points.takeIf { it > 0 }, size = AppFonts.subtitle)
                        if (item.available) Stepper(item.count.toDouble(), { n -> scope.launch { vm.setCount(item.id, n.toInt()).onFailure { overlay.showError(it) } } }, min = 1.0, max = CreateOrderUseCase.MAX_COUNT.toDouble())
                        else AppButton(i18n("common_delete"), variant = ButtonVariant.Secondary, size = ButtonSize.Small, onClick = onDelete)
                    }
                }
            }
        }
    }
}
