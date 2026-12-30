package com.carai.app.ui.carsale

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.i18n
import com.carai.app.domain.AppGraph
import com.carai.app.domain.carsale.SaleModel
import com.carai.app.domain.carsale.findModel
import com.carai.app.domain.config.Flags
import com.carai.app.domain.web.WebScenes
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppImage
import com.carai.app.uikit.components.EmptyView
import com.carai.app.uikit.components.LoadState
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.StateView
import com.carai.app.uikit.components.Text
import com.carai.app.uikit.components.rememberResource
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.router.rememberLinkOpener
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.OnPicture
import com.carai.app.uikit.util.a11y
import com.carai.app.uikit.util.plainClick
import com.carai.app.uikit.util.pressable
import com.carai.app.uikit.util.rememberSafeScope
import com.carai.app.uikit.util.throttleClick
import com.carai.app.uikit.window.LocalWindowInfo
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.gestures.detectVerticalDragGestures
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.widthIn
import com.tencent.kuikly.compose.foundation.lazy.LazyRow
import com.tencent.kuikly.compose.foundation.lazy.itemsIndexed
import com.tencent.kuikly.compose.foundation.lazy.rememberLazyListState
import com.tencent.kuikly.compose.foundation.pager.HorizontalPager
import com.tencent.kuikly.compose.foundation.pager.PagerState
import com.tencent.kuikly.compose.foundation.pager.rememberPagerState
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.graphics.Brush
import com.tencent.kuikly.compose.ui.input.pointer.pointerInput
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.compose.ui.unit.sp
import kotlinx.coroutines.launch

/**
 * 选车：一款车一张全屏海报，左右滑换车，上滑看详情。爱车页和车型链接打开的页面共用。
 * @param initial 先看哪一款，空的接着上次看的
 * @param bottom 底部导航或安全区的高度
 * @param onDark 海报铺满时通知外面：底部导航、状态栏跟着换颜色
 */
@Composable
internal fun Showroom(graph: AppGraph, top: Float, bottom: Float, initial: String = "", onDark: (Boolean) -> Unit = {}, header: @Composable () -> Unit) {
    val open by remember { graph.remoteConfig.flow(Flags.CAR_SHOWROOM) }.collectAsState(graph.remoteConfig[Flags.CAR_SHOWROOM])
    val overlay = LocalOverlay.current
    val resource = rememberResource { graph.carSale.carSaleRepository.models() }
    val models = resource.value.orEmpty()
    if (open && models.isNotEmpty()) {
        val start = remember(models) { (models.findModel(initial) ?: models.findModel(graph.carSale.lastModel))?.let(models::indexOf) ?: 0 }
        LaunchedEffect(models) { if (initial.isNotEmpty() && models.findModel(initial) == null) overlay.toast(i18n("car_sale_model_gone")) }
        val pager = rememberPagerState(start) { models.size }
        val dark = !models[pager.currentPage.coerceIn(models.indices)].lightPoster
        LaunchedEffect(dark) { onDark(dark) }
        OnPicture(dark) { Posters(graph, models, pager, top, bottom, header) }
        return
    }
    val pageDark = AppColors.isDark
    LaunchedEffect(pageDark) { onDark(pageDark) }
    Column(Modifier.fillMaxSize().background(AppColors.pageBg).padding(top = top.dp)) {
        header()
        when {
            !open -> EmptyView(i18n("car_sale_closed_now"), icon = AppIcons.CAR)
            resource.value != null -> EmptyView(i18n("car_sale_no_models"), icon = AppIcons.CAR)
            else -> StateView(resource.error?.let { LoadState.Error(it) } ?: LoadState.Loading, onRetry = resource::reload) {}
        }
    }
}

@Composable
private fun Posters(graph: AppGraph, models: List<SaleModel>, pager: PagerState, top: Float, bottom: Float, header: @Composable () -> Unit) {
    val scope = rememberSafeScope()
    val current = models[pager.currentPage.coerceIn(models.indices)]
    var detail by remember { mutableStateOf(false) }
    LaunchedEffect(current.id) {
        graph.carSale.lastModel = current.id
        graph.core.tracker.click("car_model_view", mapOf("model" to current.id))
    }
    Box(Modifier.fillMaxSize().background(AppColors.pageBg)) {
        HorizontalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 1, key = { models[it].id }) { page ->
            Poster(models[page], top + HEADER, onMore = { detail = true })
        }
        Column(Modifier.align(Alignment.BottomStart).widthIn(max = 480.dp).fillMaxWidth().padding(bottom = bottom.dp)) {
            ModelRail(models, pager.currentPage, onAll = {
                scope.launch {
                    val id = Router.pushForResult<String>(Pages.CAR_MODELS, mapOf("pick" to 1)) ?: return@launch
                    models.findModel(id)?.let { pager.scrollToPage(models.indexOf(it)) }
                }
            }) { scope.launch { pager.animateScrollToPage(it) } }
            SaleActions(current, Modifier.padding(horizontal = AppDimens.space5))
        }
        Box(Modifier.padding(top = top.dp)) { header() }
    }
    ModelSheet(graph, current, detail) { detail = false }
}

/** 顶栏的高度，海报上的文字从它下面开始 */
private const val HEADER = 56f

@Composable
private fun Poster(model: SaleModel, top: Float, onMore: () -> Unit) {
    val wide = LocalWindowInfo.current.canSplit
    val url = model.widePosterUrl.takeIf { wide && it.isNotEmpty() } ?: model.posterUrl
    val shade = AppColors.pageBg
    Box(
        Modifier.fillMaxSize().pointerInput(model.id) {
            var moved = 0f
            detectVerticalDragGestures(onDragStart = { moved = 0f }, onDragEnd = { if (moved < -SWIPE_UP.toPx()) onMore() }) { _, dy -> moved += dy }
        },
    ) {
        AppImage(url, Modifier.fillMaxSize(), placeholder = AppColors.pageBg, contentDescription = i18n("car_sale_poster", model.name, model.category))
        // 上下压暗一点，海报再花文字也看得清
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to shade.copy(alpha = 0.35f), 0.28f to shade.copy(alpha = 0f), 0.6f to shade.copy(alpha = 0f), 0.84f to shade.copy(alpha = 0.6f))))
        Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = AppDimens.space3, top = top.dp), verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Text(model.name, maxLines = 1, style = TextStyle(fontSize = AppFonts.display * 2.3f, color = AppColors.textPrimary, fontWeight = FontWeight.Bold, letterSpacing = (-2).sp))
                if (model.slogan.isNotEmpty()) Text(model.slogan, color = AppColors.textPrimary, fontSize = AppFonts.title)
                if (model.price.isNotEmpty()) Text(i18n("car_sale_price_from", model.price), Modifier.padding(top = AppDimens.space1), color = AppColors.textBody, fontSize = AppFonts.caption)
            }
            Row(
                Modifier.throttleClick(onClick = onMore).height(AppDimens.touchTarget).padding(horizontal = AppDimens.space3),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space1),
            ) {
                Text(i18n("car_sale_learn_more"), color = AppColors.textPrimary, fontSize = AppFonts.caption)
                AppIcon(AppIcons.ARROW_UP, size = AppDimens.iconS)
            }
        }
    }
}

private val SWIPE_UP = 48.dp

/** 车型名排成一行，左右滑；再多也只占这一行，完整的在「全部」里 */
@Composable
private fun ModelRail(models: List<SaleModel>, current: Int, onAll: () -> Unit, onPick: (Int) -> Unit) {
    val list = rememberLazyListState()
    // 选中的前面留两个，看得出还能往回滑
    LaunchedEffect(current) { list.animateScrollToItem((current - 2).coerceAtLeast(0)) }
    Row(Modifier.fillMaxWidth().padding(start = AppDimens.space3, end = AppDimens.space3, bottom = AppDimens.space2), verticalAlignment = Alignment.CenterVertically) {
        LazyRow(Modifier.weight(1f), state = list) {
            itemsIndexed(models, key = { _, m -> m.id }) { i, m ->
                val selected = i == current
                Box(Modifier.a11y(m.name, selected = selected).plainClick { onPick(i) }.height(AppDimens.touchTarget).padding(horizontal = AppDimens.space3), contentAlignment = Alignment.Center) {
                    Text(m.name, color = if (selected) AppColors.textPrimary else AppColors.textBody, fontSize = AppFonts.body, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal, maxLines = 1)
                }
            }
        }
        Row(Modifier.throttleClick(onClick = onAll).height(AppDimens.touchTarget).padding(horizontal = AppDimens.space2), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(i18n("car_sale_all"), color = AppColors.textPrimary, fontSize = AppFonts.caption)
            AppIcon(AppIcons.GRID, size = AppDimens.iconS)
        }
    }
}

/** 选配、预约试驾：海报上和详情里是同一组 */
@Composable
internal fun SaleActions(model: SaleModel, modifier: Modifier = Modifier) {
    val open = rememberLinkOpener(WebScenes.CAR_SALE.id)
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
        AppButton(i18n("car_sale_configure", model.name), Modifier.weight(1.3f), pill = true, enabled = model.configUrl.isNotEmpty()) { open(model.configUrl) }
        // 半透明，露出后面的海报
        Box(
            Modifier.weight(1f).pressable { Router.push(Pages.BOOKING, mapOf("type" to "test_drive", "model" to model.id)) }
                .height(AppDimens.buttonHeight).clip(RoundedCornerShape(AppDimens.buttonHeight / 2)).background(AppColors.textPrimary.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) { Text(i18n("car_sale_test_drive"), color = AppColors.textPrimary, fontSize = AppFonts.subtitle, fontWeight = FontWeight.SemiBold, maxLines = 1) }
    }
}
