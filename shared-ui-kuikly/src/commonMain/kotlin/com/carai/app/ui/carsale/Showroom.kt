package com.carai.app.ui.carsale

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.carai.app.core.i18n.i18n
import com.carai.app.domain.AppGraph
import com.carai.app.domain.carsale.SaleModel
import com.carai.app.domain.carsale.categories
import com.carai.app.domain.carsale.configurable
import com.carai.app.domain.carsale.findModel
import com.carai.app.domain.config.Flags
import com.carai.app.domain.web.WebScenes
import com.carai.app.ui.router.AppRoutes
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppIconButton
import com.carai.app.uikit.components.AppImage
import com.carai.app.uikit.components.EmptyView
import com.carai.app.uikit.components.LoadState
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.RefreshList
import com.carai.app.uikit.components.Resource
import com.carai.app.uikit.components.StateView
import com.carai.app.uikit.components.Text
import com.carai.app.uikit.components.TabBarScrollEffect
import com.carai.app.uikit.components.rememberKept
import com.carai.app.uikit.components.share.share
import com.carai.app.core.share.ShareContent
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.router.rememberLinkOpener
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.KeepFresh
import com.carai.app.uikit.util.OnPicture
import com.carai.app.uikit.util.a11y
import com.carai.app.uikit.util.plainClick
import com.carai.app.uikit.util.rememberSafeScope
import com.carai.app.uikit.util.throttleClick
import com.carai.app.uikit.window.LocalWindowInfo
import com.carai.app.uikit.window.readablePadding
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.PaddingValues
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.heightIn
import com.tencent.kuikly.compose.foundation.layout.offset
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.widthIn
import com.tencent.kuikly.compose.foundation.lazy.LazyRow
import com.tencent.kuikly.compose.foundation.lazy.items
import com.tencent.kuikly.compose.foundation.lazy.rememberLazyListState
import com.tencent.kuikly.compose.foundation.pager.HorizontalPager
import com.tencent.kuikly.compose.foundation.pager.PagerState
import com.tencent.kuikly.compose.foundation.pager.rememberPagerState
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.graphics.Brush
import com.tencent.kuikly.compose.ui.graphics.graphicsLayer
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.text.style.TextAlign
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.compose.ui.unit.sp
import kotlinx.coroutines.launch

/**
 * 选车：首屏是一款车的全屏海报，左右滑换车，顶部按分类、车型两级切换；往下滚是顾问、权益、亮点。
 * 没有车的人在爱车页直接看到它，有车的人从「选车」打开 `car_model` 页，两处共用。
 * @param initial 先看哪一款，空的接着上次看的
 * @param category [initial] 为空时，先看这个分类的第一款
 * @param bottom 底部导航或安全区的高度
 * @param onDark 海报是不是深色的，底部导航、状态栏跟着换颜色
 */
@Composable
internal fun Showroom(graph: AppGraph, top: Float, bottom: Float, initial: String = "", category: String = "", onDark: (Boolean) -> Unit = {}, header: @Composable (SaleModel?) -> Unit) {
    val open by remember { graph.remoteConfig.flow(Flags.CAR_SHOWROOM) }.collectAsState(graph.remoteConfig[Flags.CAR_SHOWROOM])
    val overlay = LocalOverlay.current
    val resource = rememberKept(graph.carSale.models)
    val models = resource.value.orEmpty()
    KeepFresh(MODELS_FRESH_MS) { graph.carSale.models.freshen(MODELS_FRESH_MS) }
    if (open && models.isNotEmpty()) {
        val ids = models.map { it.id }
        val start = remember(ids) {
            (models.findModel(initial) ?: models.firstOrNull { category.isNotEmpty() && it.category.equals(category, ignoreCase = true) } ?: models.findModel(graph.carSale.lastModel))?.let(models::indexOf) ?: 0
        }
        LaunchedEffect(ids) { if (initial.isNotEmpty() && models.findModel(initial) == null) overlay.toast(i18n("car_sale_model_gone")) }
        val pager = rememberPagerState(start) { models.size }
        val current = models[pager.currentPage.coerceIn(models.indices)]
        LaunchedEffect(current.lightPoster) { onDark(!current.lightPoster) }
        LaunchedEffect(current.id) {
            graph.carSale.lastModel = current.id
            graph.core.tracker.click("car_model_view", mapOf("model" to current.id))
        }
        OnPicture(!current.lightPoster) { ShowroomContent(resource, models, current, pager, top, bottom, header) }
        return
    }
    val pageDark = AppColors.isDark
    LaunchedEffect(pageDark) { onDark(pageDark) }
    Column(Modifier.fillMaxSize().background(AppColors.pageBg).padding(top = top.dp)) {
        header(null)
        when {
            !open -> EmptyView(i18n("car_sale_closed_now"), icon = AppIcons.CAR)
            resource.value != null -> EmptyView(i18n("car_sale_no_models"), icon = AppIcons.CAR)
            else -> StateView(resource.error?.let { LoadState.Error(it) } ?: LoadState.Loading, onRetry = resource::reload) {}
        }
    }
}

/** 车型和价格多久静默更新一次 */
private const val MODELS_FRESH_MS = 30 * 60_000L

@Composable
private fun ShowroomContent(resource: Resource<List<SaleModel>>, models: List<SaleModel>, current: SaleModel, pager: PagerState, top: Float, bottom: Float, header: @Composable (SaleModel?) -> Unit) {
    val window = LocalWindowInfo.current
    val list = rememberLazyListState()
    TabBarScrollEffect(list)
    val sides = readablePadding()
    Box(Modifier.fillMaxSize().background(AppColors.pageBg)) {
        RefreshList(resource.refreshing, resource::reload, state = list, contentPadding = PaddingValues(bottom = (bottom + 16f).dp), topInset = top.dp + 52.dp) {
            item(key = "poster") {
                // 横屏很矮时也要放得下文字和按钮
                val height = maxOf(window.heightDp, 560f).dp
                Box(Modifier.fillMaxWidth().height(height)) {
                    Overscroll(current, Modifier.fillMaxSize().offset(y = -height))
                    HorizontalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 1, key = { models[it].id }) { page -> Poster(models[page]) }
                    Column(Modifier.fillMaxSize().padding(top = top.dp + 52.dp, bottom = bottom.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        ModelTabs(models, current, pager)
                        Headline(current)
                        Box(Modifier.weight(1f))
                        Buy(current)
                    }
                }
            }
            if (current.advisorPhone.isNotEmpty()) item(key = "advisor") { Box(Modifier.padding(sides)) { Advisor(current.advisorPhone) } }
            if (current.benefits.isNotEmpty()) item(key = "benefits") { Column(Modifier.padding(sides)) { SaleSection(i18n("car_sale_benefits")); Benefits(current) } }
            if (current.features.isNotEmpty()) item(key = "features") { Column(Modifier.padding(sides)) { SaleSection(i18n("car_sale_features")); Features(current) } }
        }
        FadingHeader(list, top) { header(current) }
    }
}

/** 往下拉时海报上方露出来的部分：把海报转 180 度接着，天空连着天空，没有黑边（Kuikly 不支持负数缩放，不能直接翻转） */
@Composable
private fun Overscroll(model: SaleModel, modifier: Modifier) {
    Box(modifier) {
        Box(Modifier.fillMaxSize().graphicsLayer(rotationZ = 180f)) { AppImage(model.poster(), Modifier.fillMaxSize(), placeholder = AppColors.pageBg) }
        Box(Modifier.fillMaxSize().background(AppColors.pageBg.copy(alpha = SHADE)))
    }
}

@Composable
private fun SaleModel.poster() = widePosterUrl.takeIf { LocalWindowInfo.current.canSplit && it.isNotEmpty() } ?: posterUrl

/** 海报最上面压暗多少 */
private const val SHADE = 0.4f

@Composable
private fun Poster(model: SaleModel) {
    val shade = AppColors.pageBg
    Box(Modifier.fillMaxSize()) {
        AppImage(model.poster(), Modifier.fillMaxSize(), placeholder = shade, contentDescription = i18n("car_sale_poster", model.name, model.category))
        // 上面压暗一点保证文字清楚；下面融进页面底色，往下滚时看不出接缝
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to shade.copy(alpha = SHADE), 0.32f to shade.copy(alpha = 0f), 0.6f to shade.copy(alpha = 0f), 0.84f to shade.copy(alpha = 0.88f), 1f to shade)))
    }
}

/** 第一行是分类，第二行是这一类的车型；海报左右滑过去时跟着走 */
@Composable
private fun ModelTabs(models: List<SaleModel>, current: SaleModel, pager: PagerState) {
    val scope = rememberSafeScope()
    val go: (SaleModel) -> Unit = { m -> scope.launch { pager.scrollToPage(models.indexOf(m)) } }
    Column(Modifier.fillMaxWidth()) {
        val categories = models.categories()
        if (categories.size > 1) LazyRow(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 14.dp)) {
            items(categories, key = { it }) { c -> TabText(c, c == current.category, first = true) { if (c != current.category) go(models.first { it.category == c }) } }
        }
        LazyRow(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 14.dp)) {
            items(models.filter { it.category == current.category }, key = { it.id }) { m -> TabText(m.id, m.id == current.id, first = false) { go(m) } }
        }
    }
}

@Composable
private fun TabText(text: String, selected: Boolean, first: Boolean, onClick: () -> Unit) {
    Box(Modifier.a11y(text, selected = selected).plainClick(onClick = onClick).height(AppDimens.touchTarget).padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
        Text(
            text, color = if (selected) AppColors.textPrimary else AppColors.textBody.copy(alpha = 0.8f),
            fontSize = if (!first) AppFonts.body else if (selected) AppFonts.title * 1.1f else AppFonts.subtitle, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal, maxLines = 1,
        )
    }
}

@Composable
private fun Headline(model: SaleModel) {
    val open = rememberLinkOpener(WebScenes.CAR_SALE.id)
    Column(Modifier.fillMaxWidth().padding(horizontal = AppDimens.space5, vertical = AppDimens.space5), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(AppDimens.space1)) {
        Text(model.name, style = TextStyle(fontSize = AppFonts.display * 1.35f, color = AppColors.textPrimary, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center))
        if (model.slogan.isNotEmpty()) Text(model.slogan, style = TextStyle(fontSize = AppFonts.title, color = AppColors.textPrimary, fontWeight = FontWeight.Light, letterSpacing = 3.sp, textAlign = TextAlign.Center))
        if (model.detailUrl.isNotEmpty()) Box(Modifier.throttleClick { open(model.detailUrl) }.heightIn(min = AppDimens.touchTarget), contentAlignment = Alignment.Center) {
            Row(Modifier.background(AppColors.pageBg.copy(alpha = 0.34f), RoundedCornerShape(AppDimens.radiusSmall)).padding(start = 12.dp, end = 8.dp, top = 7.dp, bottom = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(i18n("car_sale_details"), color = AppColors.textPrimary, fontSize = AppFonts.caption)
                AppIcon(AppIcons.ARROW_RIGHT, size = 14.dp)
            }
        }
    }
}

@Composable
private fun Buy(model: SaleModel) {
    Column(Modifier.widthIn(max = 480.dp).fillMaxWidth().padding(horizontal = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        val price = listOf(if (model.price.isEmpty()) "" else i18n("car_sale_price_from", model.price), model.benefitText).filter { it.isNotEmpty() }.joinToString(" · ")
        if (price.isNotEmpty()) Text(price, Modifier.padding(bottom = AppDimens.space4), color = AppColors.textBody, fontSize = AppFonts.body, textAlign = TextAlign.Center)
        if (model.specs.isNotEmpty()) FactRow(model.specs.take(3).map { it.value to it.label })
        Row(Modifier.fillMaxWidth().padding(top = AppDimens.space5), horizontalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
            PillButton(i18n("car_sale_test_drive"), Modifier.weight(1f), primary = !model.configurable) { Router.push(Pages.BOOKING, mapOf("type" to "test_drive", "model" to model.id)) }
            if (model.configurable) PillButton(i18n("car_sale_configure"), Modifier.weight(1f)) { Router.push(Pages.CAR_CONFIG, mapOf("model" to model.id)) }
        }
        Box(Modifier.padding(vertical = AppDimens.space3)) { AppIcon(AppIcons.ARROW_DOWN, size = AppDimens.iconM, tint = AppColors.textBody) }
    }
}

/** 顶栏右边：心愿单、分享这款车 */
@Composable
internal fun ShowroomActions(graph: AppGraph, model: SaleModel?) {
    val overlay = LocalOverlay.current
    val scope = rememberSafeScope()
    val wishes by graph.carSale.wishes.items.collectAsState()
    AppIconButton(AppIcons.HEART, i18n("car_sale_wish") + if (wishes.isEmpty()) "" else " ${wishes.size}", tint = AppColors.textPrimary) { Router.push(Pages.CAR_WISHES) }
    if (model != null) AppIconButton(AppIcons.SHARE, i18n("common_share"), tint = AppColors.textPrimary) {
        scope.launch { overlay.share(ShareContent.Link(AppRoutes.shareUrl("/models/${model.id}"), model.name, model.slogan, model.posterUrl.takeIf { it.startsWith("http") }.orEmpty())) }
    }
}
