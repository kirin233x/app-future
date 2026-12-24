package com.carai.app.ui.service

import com.carai.app.uikit.window.readablePadding
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.components.CellGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import com.carai.app.uikit.util.rememberSafeScope
import androidx.compose.runtime.setValue
import com.carai.app.core.result.onFailure
import com.carai.app.core.result.onSuccess
import com.carai.app.core.time.AppClock
import com.carai.app.core.time.DateTimes
import com.carai.app.domain.service.BookingType
import com.carai.app.domain.service.Store
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.rememberLeaveGuard
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppDivider
import com.carai.app.uikit.components.AppTextArea
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.BottomActionBar
import com.carai.app.uikit.components.CityPickerSheet
import com.carai.app.uikit.components.DatePickerSheet
import com.carai.app.uikit.components.ListItem
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.SheetAction
import com.carai.app.uikit.components.overlay.keyboardPadding
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page
import kotlinx.coroutines.launch
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

/** 维保 / 试驾预约。参数：type=maintenance|test_drive */
@Page(Pages.BOOKING)
internal class BookingPage : AppPage() {
    @Composable
    override fun Content() {
        val type = BookingType.of(params.optString("type"))
        val scope = rememberSafeScope()
        val overlay = LocalOverlay.current
        val garage by graph.vehicles.garage.collectAsState()
        var city by remember { mutableStateOf("深圳市") }
        // null = 当前车；只影响这次预约，不切换当前车
        var pickedVin by remember { mutableStateOf<String?>(null) }
        val vehicle = garage.vehicles.firstOrNull { it.vin == pickedVin } ?: garage.current
        var store by remember { mutableStateOf<Store?>(null) }
        var date by remember { mutableStateOf<LocalDate?>(null) }
        var remark by remember { mutableStateOf("") }
        var submitting by remember { mutableStateOf(false) }
        var showCity by remember { mutableStateOf(false) }
        var showDate by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { if (type == BookingType.MAINTENANCE && !garage.loaded) graph.vehicles.refresh() }

        Column(Modifier.fillMaxSize().background(AppColors.pageBg).keyboardPadding()) {
            AppTopBar(type.title, topInset, onBack = rememberLeaveGuard(store != null || date != null || remark.isNotBlank()))
            LazyColumn(Modifier.weight(1f), contentPadding = readablePadding(top = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item {
                    CellGroup {
                        if (type == BookingType.MAINTENANCE) {
                            val several = garage.vehicles.size > 1
                            ListItem(
                                "车辆", vehicle?.name ?: "去绑定", icon = AppIcons.CAR, showArrow = vehicle == null || several,
                                onClick = if (vehicle == null) ({ Router.push(Pages.BIND_VEHICLE) }) else if (several) ({
                                    scope.launch {
                                        val list = garage.vehicles
                                        overlay.actionSheet(list.map { SheetAction(it.name, description = it.plate.ifEmpty { it.model }, selected = it.vin == vehicle.vin) }, "选择车辆")?.let { pickedVin = list[it].vin }
                                    }
                                }) else null,
                            )
                        }
                        ListItem("城市", city, icon = AppIcons.LOCATION, onClick = { showCity = true })
                        ListItem("门店", store?.name ?: "请选择", icon = AppIcons.STORE, onClick = {
                            scope.launch {
                                overlay.withLoading { graph.serviceRepository.stores(city) }
                                    .onSuccess { list ->
                                        if (list.isEmpty()) overlay.toast("${city}暂时没有门店，换个城市试试")
                                        else overlay.actionSheet(list.map { SheetAction(it.name, description = it.address, selected = it.id == store?.id) }, "选择门店")?.let { store = list[it] }
                                    }
                                    .onFailure { overlay.toast(it.userMessage) }
                            }
                        })
                        ListItem("日期", date?.let { DateTimes.format(it) } ?: "请选择", icon = AppIcons.CALENDAR, onClick = { showDate = true })
                    }
                }
                item { AppCard("备注") { AppTextArea(remark, { remark = it }, "选填", maxLength = 100, minHeight = 80.dp) } }
            }
            BottomActionBar(bottomInset) {
                AppButton("提交预约", Modifier.fillMaxWidth(), loading = submitting) {
                    scope.launch {
                        submitting = true
                        val r = graph.createBooking(type, store, date, vehicle?.vin, remark)
                        submitting = false
                        r.onSuccess {
                            val view = overlay.confirm("预约已提交", "${it.storeName}\n${it.date} · ${it.status}", confirmText = "查看预约", cancelText = "知道了")
                            if (view) Router.replace(Pages.BOOKINGS) else Router.back()
                        }.onFailure { overlay.toast(it.userMessage) }
                    }
                }
            }
        }
        CityPickerSheet(showCity, onDismiss = { showCity = false }) { path ->
            showCity = false
            path.lastOrNull()?.name?.let { if (it != city) { city = it; store = null } }
        }
        BookingDateSheet(showDate, date, graph.clock, onDismiss = { showDate = false }) {
            date = it
            showDate = false
        }
    }
}

/** 选预约日期：明天起 60 天内。新建和改期共用 */
@Composable
internal fun BookingDateSheet(visible: Boolean, selected: LocalDate?, clock: AppClock, onDismiss: () -> Unit, onPick: (LocalDate) -> Unit) {
    val tomorrow = remember(visible) { DateTimes.today(clock = clock).plus(1, DateTimeUnit.DAY) }
    DatePickerSheet(visible, selected?.takeIf { it >= tomorrow } ?: tomorrow, onDismiss = onDismiss, min = tomorrow, max = tomorrow.plus(60, DateTimeUnit.DAY), onConfirm = onPick)
}
