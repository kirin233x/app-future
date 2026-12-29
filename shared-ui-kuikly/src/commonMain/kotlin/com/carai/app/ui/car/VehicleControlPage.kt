package com.carai.app.ui.car

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.i18n
import com.carai.app.core.result.AppResult
import com.carai.app.domain.vehicle.Freshness
import com.carai.app.domain.vehicle.StatusPart
import com.carai.app.domain.vehicle.UnlockNotice
import com.carai.app.domain.vehicle.Vehicle
import com.carai.app.domain.vehicle.VehicleAbility
import com.carai.app.domain.vehicle.VehicleStatus
import com.carai.app.domain.vehicle.freshness
import com.carai.app.domain.vehicle.livery.openParts
import com.carai.app.domain.vehicle.supports
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.HintText
import com.carai.app.ui.common.rememberNow
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppIconButton
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.LoadState
import com.carai.app.uikit.components.LoadingView
import com.carai.app.uikit.components.StateView
import com.carai.app.uikit.components.rememberResource
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.window.readablePadding
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.lazy.rememberLazyListState
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page

/** 车辆控制：车辆状态 + 全部指令 + 空调 + 胎压。前置条件在路由表声明：登录、控车协议、已绑车 */
@Page(Pages.VEHICLE_CONTROL)
internal class VehicleControlPage : AppPage() {
    @Composable
    override fun Content() {
        // deeplink 直达时车库可能还没加载
        val load = rememberResource {
            val garage = graph.vehicles.garage.value
            when (val r = if (garage.loaded) AppResult.Success(garage) else graph.vehicles.refresh()) {
                is AppResult.Failure -> r
                is AppResult.Success -> graph.vehicles.refreshStatus()
            }
        }
        val status by graph.vehicles.status.collectAsState()
        val garage by graph.vehicles.garage.collectAsState()
        val car = rememberCarScene()
        val s = status
        val vehicle = garage.current
        val now = rememberNow(graph)
        val notice by graph.car.unlockNotice.notice.collectAsState()
        val bottom = (bottomInset + 16).dp
        val list = rememberLazyListState()
        // 提醒插在最上面，列表会停在原来那张卡片上，不滚回去就看不到
        LaunchedEffect(notice) { if (notice != null) list.animateScrollToItem(0) }
        if (s != null && vehicle != null && !car.broken) {
            CarStagePage(
                list, topInset, bottom, headroom = CALLOUT_ROOM.dp * AppFonts.scale,
                header = { TopBar(Color.Transparent) },
                scene = { area -> CarStage(car, s.openParts(now), yaw = 118f, distance = 6.6f, modifier = Modifier.fillMaxSize().centerCarBelow(area.top)) },
                overlay = { area ->
                    if (car.model == null) LoadingView(Modifier.align(Alignment.Center))
                    else FadeOnScroll(area, Modifier.fillMaxSize()) { CarCallouts(car.view, vehicleCallouts(graph, vehicle, s, now), top = area.header) }
                },
                cards = controlCards(vehicle, s, now, notice, showArt = false),
            )
            return
        }
        // 还没有车况，或显示不了 3D：车图放在卡片里
        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            TopBar(AppColors.cardBg)
            StateView(if (s != null) LoadState.Content else load.loadState, onRetry = load::reload, loading = { DashboardSkeleton() }) {
                if (s != null) CardColumn(list, readablePadding(), bottom, top = 12.dp, cards = controlCards(vehicle, s, now, notice, showArt = true))
            }
        }
    }

    @Composable
    private fun TopBar(background: Color) =
        AppTopBar(i18n("car_vehicle_controls"), topInset, containerColor = background) { AppIconButton(AppIcons.HISTORY, i18n("car_control_history")) { Router.push(Pages.CONTROL_RECORDS) } }

    private fun controlCards(vehicle: Vehicle?, s: VehicleStatus, now: Long, notice: UnlockNotice?, showArt: Boolean): CardScope.() -> Unit = {
        if (notice != null) card("unlock_notice") { UnlockNoticeCard(graph, notice) }
        card("controls") {
            AppCard {
                if (showArt) VehicleArt(vehicle, s, now, Modifier.padding(horizontal = AppDimens.space5, vertical = AppDimens.space2))
                vehicle?.let { VehicleControls(graph, s, vehicleControls(it, modes = false), now) }
                if (s.driving && s.freshness(StatusPart.MOTION, now) == Freshness.LIVE) HintText(i18n("car_driving_hint"))
            }
        }
        if (vehicle != null) {
            if (vehicle.supports(VehicleAbility.CLIMATE)) card("climate") { AppCard(i18n("car_climate"), subtitle = cabinText(s, now)) { ClimatePanel(graph, s, now) } }
            card("modes") { VehicleModes(graph, vehicle, s, now) }
        }
        card("tires") { TireInfo(s, now) }
    }

    private companion object {
        /** 画面上控车文字和竖线的高度 */
        const val CALLOUT_ROOM = 84
    }
}
