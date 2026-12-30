package com.carai.app.ui.main

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.carai.app.core.i18n.i18n
import com.carai.app.domain.carsale.CarSlot
import com.carai.app.domain.carsale.carSlots
import com.carai.app.domain.config.Flags
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.car.CarSideArt
import com.carai.app.ui.carsale.ART_RATIO
import com.carai.app.ui.carsale.CarSketch
import com.carai.app.ui.carsale.parseColor
import com.carai.app.ui.common.HintText
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppImage
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.Tag
import com.carai.app.uikit.components.Text
import com.carai.app.uikit.components.rememberResource
import com.carai.app.uikit.motion.Reveal
import com.carai.app.uikit.motion.RevealFrom
import com.carai.app.uikit.motion.rememberRevealGroup
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.a11y
import com.carai.app.uikit.util.pressable
import com.carai.app.uikit.window.readablePadding
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.aspectRatio
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.foundation.lazy.itemsIndexed
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.graphics.Brush
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.layout.ContentScale
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page

/** 我的车库：每辆车一个车位，点一辆就回到爱车页看它。参数 selected 是正在看的；交回选中的车位 key */
@Page(Pages.CAR_BAYS)
internal class CarBaysPage : AppPage() {
    @Composable
    override fun Content() {
        val garage by graph.carApi.garage.collectAsState(graph.carApi.garageNow)
        val vehicles by graph.vehicles.garage.collectAsState()
        val orders by graph.carSale.orders.waiting.collectAsState()
        val showroom = remember { graph.remoteConfig[Flags.CAR_SHOWROOM] }
        val sketch = rememberResource { graph.carSale.carSaleRepository.models() }.value?.firstOrNull { it.sketchUrl.isNotEmpty() }?.sketchUrl.orEmpty()
        val selected = params.optString("selected")
        val reveal = rememberRevealGroup()
        // 页面被系统回收后单独恢复时，车和订单都还没加载
        LaunchedEffect(Unit) { graph.carApi.ensureLoaded(); graph.carSale.orders.refresh() }
        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(i18n("car_home_garage"), topInset)
            LazyColumn(Modifier.weight(1f), contentPadding = readablePadding(top = 4.dp, bottom = (bottomInset + 16).dp), verticalArrangement = Arrangement.spacedBy(AppDimens.gap)) {
                itemsIndexed(carSlots(garage, orders, showroom), key = { _, s -> s.key }) { i, slot ->
                    Reveal(index = i, from = RevealFrom.SCALE, group = reveal) {
                        val current = slot.key == selected
                        when (slot) {
                            is CarSlot.Owned -> {
                                val car = vehicles.vehicles.firstOrNull { it.vin == slot.vin }
                                Bay(slot.name, listOfNotNull(car?.model, car?.plate).filter { it.isNotEmpty() }.joinToString(" · "), null, AppColors.brandSoft, current, { Router.back(slot.key) }) {
                                    val art: @Composable () -> Unit = { CarSideArt(Modifier.fillMaxWidth()) }
                                    if (car == null || car.imageUrl.isEmpty()) art()
                                    else AppImage(car.imageUrl, Modifier.fillMaxWidth().aspectRatio(ART_RATIO), ContentScale.Fit, placeholder = Color.Transparent, fallback = art)
                                }
                            }
                            is CarSlot.Waiting -> Bay(slot.order.modelName, listOf(slot.order.deliveryText, slot.order.deliveryHint).filter { it.isNotEmpty() }.joinToString(" "), slot.order.stage.title, parseColor(slot.order.tint) ?: AppColors.brandSoft, current, { Router.back(slot.key) }) {
                                CarSketch(slot.order.sketchUrl, slot.order.imageUrl, slot.order.painted, Modifier.fillMaxWidth())
                            }
                            CarSlot.Showroom -> Bay(i18n("car_home_empty_slot"), i18n("car_home_empty_slot_hint"), i18n("car_sale"), AppColors.track, current, { Router.back(slot.key) }) {
                                CarSketch(sketch, "", 0f, Modifier.fillMaxWidth())
                            }
                        }
                    }
                }
                item(key = "manage") {
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
                        AppButton(i18n("car_home_bind_owned"), Modifier.fillMaxWidth(), variant = ButtonVariant.Secondary) { Router.push(Pages.BIND_VEHICLE) }
                        AppButton(i18n("car_manage_vehicles"), Modifier.fillMaxWidth(), variant = ButtonVariant.Secondary) { Router.push(Pages.GARAGE) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Bay(name: String, hint: String, tag: String?, tint: Color, current: Boolean, onClick: () -> Unit, art: @Composable () -> Unit) {
    // 深色外观下车漆的底色只带一点，文字才看得清
    val top = if (AppColors.isDark) tint.copy(alpha = 0.3f) else tint
    Column(
        Modifier.fillMaxWidth().a11y(name, selected = current).pressable(onClick = onClick).clip(RoundedCornerShape(AppDimens.radiusSheet))
            .background(Brush.verticalGradient(listOf(top, top.copy(alpha = top.alpha * 0.35f)))).padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 12.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
            Column(Modifier.weight(1f)) {
                Text(name, color = AppColors.textPrimary, fontSize = AppFonts.title * 1.15f, fontWeight = FontWeight.Bold, maxLines = 1)
                HintText(hint, maxLines = 1)
            }
            if (tag != null) Tag(tag, color = AppColors.textPrimary)
        }
        Box(Modifier.fillMaxWidth().padding(start = 40.dp), contentAlignment = Alignment.Center) { art() }
    }
}
