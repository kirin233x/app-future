package com.carai.app.ui.mall

import androidx.compose.runtime.collectAsState
import com.carai.app.core.i18n.tr
import com.carai.app.uikit.components.NoticeBar
import com.carai.app.domain.mall.ProductFit
import com.carai.app.domain.mall.fitFor
import com.carai.app.domain.mall.record
import com.tencent.kuikly.compose.foundation.layout.PaddingValues
import com.carai.app.uikit.window.LocalWindowInfo
import com.carai.app.uikit.components.SplitLayout
import com.carai.app.core.window.WindowInfo
import com.carai.app.core.util.Formats
import kotlin.math.roundToInt
import com.carai.app.core.result.onFailure
import com.carai.app.core.result.onSuccess
import com.carai.app.domain.router.LoginRequired
import com.carai.app.uikit.components.AppIconButton
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.util.rememberSafeScope
import kotlinx.coroutines.launch
import com.carai.app.uikit.window.readablePadding
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.components.Tag
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.BodyText
import com.carai.app.ui.common.HintText
import com.carai.app.ui.common.TitleText
import com.carai.app.ui.router.AppRoutes
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.Banner
import com.carai.app.uikit.components.BannerItem
import com.carai.app.uikit.components.BottomActionBar
import com.carai.app.uikit.components.CellGroup
import com.carai.app.uikit.components.ChipGroup
import com.carai.app.uikit.components.ListItem
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.PriceText
import com.carai.app.uikit.components.StateView
import com.carai.app.uikit.components.Stepper
import com.carai.app.uikit.components.rememberResource
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page

/** 商品详情。参数：id */
@Page(Pages.PRODUCT_DETAIL)
internal class ProductDetailPage : AppPage() {
    @Composable
    override fun Content() {
        val id = params.optString("id")
        val overlay = LocalOverlay.current
        val scope = rememberSafeScope()
        val product = rememberResource(id) { graph.mall.mallRepository.product(id) }
        LaunchedEffect(product.value?.id) { product.value?.let { graph.browsingApi.record(it) } }
        val garage by graph.carApi.garage.collectAsState(graph.carApi.garageNow)
        // 从链接直接进来时车库还没加载；挑车型的商品才需要
        LaunchedEffect(product.value?.id) { if (product.value?.fitModels?.isNotEmpty() == true && graph.sessionManager.isLoggedIn) graph.carApi.ensureLoaded() }
        var spec by remember { mutableStateOf(setOf(0)) }
        var count by remember { mutableStateOf(1.0) }
        var imageIndex by remember { mutableStateOf(0) }

        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(tr("商品详情", "Product details"), topInset) {
                val p = product.value ?: return@AppTopBar
                Row {
                    AppIconButton(AppIcons.STAR, if (p.favorited) tr("取消收藏", "Unsave") else tr("收藏", "Save"), tint = if (p.favorited) AppColors.warning else AppColors.textPrimary) {
                        if (Router.ensure(LoginRequired)) scope.launch {
                            graph.mall.toggleProductFavorite(p).onSuccess { product.update(it); overlay.toast(if (it.favorited) tr("已收藏", "Saved to favorites") else tr("已取消收藏", "Removed from favorites")) }.onFailure { overlay.toast(it.userMessage) }
                        }
                    }
                    AppIconButton(AppIcons.SHARE, tr("分享", "Share")) { graph.core.system.share(p.title, AppRoutes.shareUrl("/product/${p.id}"), tr("CarAI 精选", "CarAI Shop")) }
                }
            }
            Box(Modifier.weight(1f)) {
                StateView(product.loadState, onRetry = product::reload) {
                    val p = product.value ?: return@StateView
                    // 宽屏上方图会占满首屏，改为图在左、信息在右
                    val split = LocalWindowInfo.current.canSplit
                    val images: @Composable () -> Unit = {
                        // 折叠、展开会把图换到另一栏，要接着看原来那张
                        Banner(p.images.map { BannerItem(it) }, aspectRatio = 1f, autoPlayMs = 0, initialPage = imageIndex, onPageChange = { imageIndex = it }) { overlay.previewImages(p.images, p.images.indexOf(it.imageUrl)) }
                    }
                    SplitLayout(!split, Modifier.fillMaxSize(), ratio = 0.5f, twoPaneMinWidth = WindowInfo.SPLIT_MIN_WIDTH.dp, list = {
                        if (split) LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 24.dp, end = 12.dp, top = 16.dp, bottom = 16.dp)) { item { images() } }
                    }, detail = { LazyColumn(
                        Modifier.fillMaxSize(),
                        contentPadding = if (split) PaddingValues(start = 12.dp, end = 24.dp, top = 16.dp, bottom = 16.dp) else readablePadding(top = 16.dp, bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (!split) item { images() }
                        item {
                            AppCard {
                                PriceText(p.priceCents, originalCents = p.originalCents, points = p.points)
                                TitleText(p.title)
                                if (p.tags.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(AppDimens.space1)) { p.tags.forEach { Tag(it) } }
                                HintText(p.description)
                                when (val fit = p.fitFor(garage.current)) {
                                    is ProductFit.Fits -> NoticeBar(tr("适配你的「${fit.car.name}」", "Fits your “${fit.car.name}”"), color = AppColors.success, icon = AppIcons.CAR, scroll = false)
                                    is ProductFit.NotFits -> NoticeBar(tr("不适配你的「${fit.car.name}」，适用于 ${p.fitModels.joinToString("、")}", "Doesn't fit your “${fit.car.name}”. Made for ${p.fitModels.joinToString(", ")}"), icon = AppIcons.CAR, scroll = false)
                                    null -> Unit
                                }
                            }
                        }
                        item {
                            AppCard(tr("规格", "Options"), subtitle = tr("已选：${spec.mapNotNull { p.specs.getOrNull(it) }.joinToString().ifEmpty { "默认" }} × ${count.toInt()}", "Selected: ${spec.mapNotNull { p.specs.getOrNull(it) }.joinToString().ifEmpty { "Default" }} × ${count.toInt()}")) {
                                ChipGroup(p.specs, spec, { spec = it })
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    BodyText(tr("数量", "Quantity"), Modifier.weight(1f))
                                    Stepper(count, { count = it }, min = 1.0, max = 99.0)
                                }
                            }
                        }
                        item {
                            CellGroup {
                                if (p.reviewCount == 0) ListItem(tr("商品评价", "Reviews"), tr("暂无评价", "No reviews yet"), showArrow = false)
                                else ListItem(tr("商品评价 ${Formats.count(p.reviewCount)}", "Reviews ${Formats.count(p.reviewCount)}"), tr("${(p.rating * 10).roundToInt() / 10f} 分", "${(p.rating * 10).roundToInt() / 10f}"), onClick = { Router.push(Pages.REVIEWS, mapOf("id" to id)) })
                            }
                        }
                    } })
                }
            }
            BottomActionBar(bottomInset) {
                AppButton(tr("立即购买", "Buy now"), Modifier.fillMaxWidth(), enabled = product.value != null) {
                    val specs = spec.mapNotNull { product.value?.specs?.getOrNull(it) }.joinToString()
                    Router.push(Pages.ORDER_CONFIRM, mapOf("id" to id, "spec" to specs, "count" to count.toInt()))
                }
            }
        }
    }
}
