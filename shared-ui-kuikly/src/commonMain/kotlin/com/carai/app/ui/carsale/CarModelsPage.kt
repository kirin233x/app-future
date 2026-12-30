package com.carai.app.ui.carsale

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.i18n
import com.carai.app.domain.carsale.SaleModel
import com.carai.app.domain.carsale.categories
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppIconButton
import com.carai.app.uikit.components.AppImage
import com.carai.app.uikit.components.EmptyView
import com.carai.app.uikit.components.StateView
import com.carai.app.uikit.components.Text
import com.carai.app.uikit.components.rememberResource
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.LightStatusBar
import com.carai.app.uikit.util.OnPicture
import com.carai.app.uikit.util.a11y
import com.carai.app.uikit.util.plainClick
import com.carai.app.uikit.util.pressable
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.PaddingValues
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.lazy.LazyRow
import com.tencent.kuikly.compose.foundation.lazy.grid.GridCells
import com.tencent.kuikly.compose.foundation.lazy.grid.LazyVerticalGrid
import com.tencent.kuikly.compose.foundation.lazy.grid.items
import com.tencent.kuikly.compose.foundation.lazy.items
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.graphics.Brush
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page

/**
 * 全部车型，按分类筛选：`carai://car_models?category=SUV`。
 * 参数 category 可选；pick=1 时点一款把车型 id 交回上一页，否则打开那款车
 */
@Page(Pages.CAR_MODELS)
internal class CarModelsPage : AppPage() {
    @Composable
    override fun Content() {
        val pick = params.optString("pick") == "1"
        val models = rememberResource { graph.carSale.carSaleRepository.models() }
        val all = models.value.orEmpty()
        var category by remember { mutableStateOf(params.optString("category")) }
        val categories = all.categories()
        // 链接里的分类写错了就显示全部
        val chosen = categories.firstOrNull { it.equals(category, ignoreCase = true) }
        LightStatusBar()
        // 海报墙固定用深色，图片更突出
        OnPicture(dark = true) {
            Column(Modifier.fillMaxSize().background(AppColors.pageBg).padding(top = topInset.dp)) {
                Row(Modifier.fillMaxWidth().height(52.dp).padding(start = AppDimens.space3, end = AppDimens.space1), verticalAlignment = Alignment.CenterVertically) {
                    LazyRow(Modifier.weight(1f)) {
                        items(listOf<String?>(null) + categories, key = { it ?: "" }) { c -> Category(c ?: i18n("car_sale_all_models"), c == chosen) { category = c.orEmpty() } }
                    }
                    AppIconButton(AppIcons.CLOSE, i18n("ui_close"), tint = AppColors.textPrimary) { Router.back() }
                }
                StateView(models.loadState, onRetry = models::reload) {
                    val shown = all.filter { chosen == null || it.category == chosen }
                    if (shown.isEmpty()) EmptyView(i18n("car_sale_no_models"), icon = AppIcons.CAR)
                    else LazyVerticalGrid(
                        GridCells.Adaptive(156.dp), Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = (bottomInset + 16).dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(shown, key = { it.id }) { m -> PosterTile(m) { if (pick) Router.back(m.id) else Router.push(Pages.CAR_MODEL, mapOf("id" to m.id)) } }
                    }
                }
            }
        }
    }
}

@Composable
private fun Category(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(Modifier.a11y(text, selected = selected).plainClick(onClick = onClick).height(AppDimens.touchTarget).padding(horizontal = AppDimens.space2), contentAlignment = Alignment.Center) {
        Text(text, color = if (selected) AppColors.textPrimary else AppColors.textSecondary, fontSize = AppFonts.title, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal, maxLines = 1)
    }
}

@Composable
private fun PosterTile(model: SaleModel, onClick: () -> Unit) {
    Box(Modifier.a11y(i18n("car_sale_poster", model.name, model.category)).pressable(onClick = onClick).fillMaxWidth().height(224.dp).clip(RoundedCornerShape(AppDimens.radiusCard)).background(AppColors.cardBg)) {
        AppImage(model.posterUrl, Modifier.fillMaxSize(), placeholder = AppColors.cardBg)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.55f to AppColors.pageBg.copy(alpha = 0f), 1f to AppColors.pageBg.copy(alpha = 0.75f))))
        Column(Modifier.align(Alignment.BottomStart).padding(14.dp)) {
            Text(model.name, color = AppColors.textPrimary, fontSize = AppFonts.title * 1.3f, fontWeight = FontWeight.Bold, maxLines = 1)
            if (model.price.isNotEmpty()) Text(i18n("car_sale_price_from", model.price), color = AppColors.textBody, fontSize = AppFonts.caption, maxLines = 1)
        }
    }
}
