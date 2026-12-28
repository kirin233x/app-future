package com.carai.app.ui.mall

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.i18n
import com.carai.app.core.util.Formats
import com.carai.app.domain.AppGraph
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppIconButton
import com.carai.app.uikit.components.BadgedBox
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp

/** 购物车入口，右上角是商品种数。[holding] 为 true 时先不更新数字：加购动画落地后再变 */
@Composable
internal fun CartButton(graph: AppGraph, modifier: Modifier = Modifier, holding: Boolean = false) {
    val cart by graph.mall.cart.state.collectAsState()
    // 数字不是要紧的内容，取不到就不显示，进购物车页会再取
    LaunchedEffect(cart.loginId) { if (cart.loginId != null && cart.items == null) graph.mall.cart.refresh() }
    var shown by remember { mutableStateOf(cart.size) }
    LaunchedEffect(cart.size, holding) { if (!holding) shown = cart.size }
    BadgedBox(Formats.badge(shown), modifier, inset = 12.dp) {
        AppIconButton(AppIcons.CART, if (shown > 0) i18n("mall_cart_count", shown) else i18n("mall_cart"), tint = AppColors.textPrimary) { Router.push(Pages.CART) }
    }
}
