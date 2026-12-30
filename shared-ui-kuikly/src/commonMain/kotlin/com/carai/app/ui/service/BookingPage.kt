package com.carai.app.ui.service

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.i18n
import com.carai.app.core.result.onFailure
import com.carai.app.core.result.onSuccess
import com.carai.app.core.time.DateTimes
import com.carai.app.domain.service.BookingType
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.rememberLeaveGuard
import com.carai.app.ui.common.rememberMapLauncher
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppTextArea
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.BottomActionBar
import com.carai.app.uikit.components.CellGroup
import com.carai.app.uikit.components.CityPickerSheet
import com.carai.app.uikit.components.DatePickerSheet
import com.carai.app.uikit.components.ListItem
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.SheetAction
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.util.rememberSafeScope
import com.carai.app.uikit.util.rememberViewModel
import com.carai.app.uikit.window.readablePadding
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

/** 维保 / 试驾预约。参数：type=maintenance|test_drive；试驾时 model 是想试的车型，可选 */
@Page(Pages.BOOKING)
internal class BookingPage : AppPage() {
    @Composable
    override fun Content() {
        val type = BookingType.of(params.optString("type"))
        val model = params.optString("model").take(MODEL_LENGTH).takeIf { type == BookingType.TEST_DRIVE && it.isNotBlank() }
        val scope = rememberSafeScope()
        val overlay = LocalOverlay.current
        val vm = rememberViewModel(type) { graph.service.bookingViewModel(type, it) }
        val state by vm.state.collectAsState()
        val vehicle = state.vehicle
        val navigateTo = rememberMapLauncher(graph)
        var remark by remember { mutableStateOf("") }
        var showCity by remember { mutableStateOf(false) }
        var showDate by remember { mutableStateOf(false) }

        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(type.title, topInset, onBack = rememberLeaveGuard(state.edited || remark.isNotBlank()))
            LazyColumn(Modifier.weight(1f), contentPadding = readablePadding(top = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item {
                    CellGroup {
                        if (type == BookingType.MAINTENANCE) {
                            val several = state.garage.cars.size > 1
                            ListItem(
                                i18n("service_vehicle"), vehicle?.name ?: i18n("service_add_vehicle"), icon = AppIcons.CAR, showArrow = vehicle == null || several,
                                onClick = if (vehicle == null) ({ Router.push(Pages.BIND_VEHICLE) }) else if (several) ({
                                    scope.launch {
                                        val list = state.garage.cars
                                        overlay.actionSheet(list.map { SheetAction(it.name, description = it.plate.ifEmpty { it.model }, selected = it.vin == vehicle.vin) }, i18n("service_choose_vehicle"))?.let { vm.pickCar(list[it].vin) }
                                    }
                                }) else null,
                            )
                        }
                        if (model != null) ListItem(i18n("service_model"), model, showArrow = false, icon = AppIcons.CAR)
                        ListItem(i18n("service_city"), state.city, icon = AppIcons.LOCATION, onClick = { showCity = true })
                        ListItem(i18n("service_store"), state.store?.name ?: i18n("service_select"), icon = AppIcons.STORE, onClick = {
                            scope.launch {
                                overlay.withLoading { vm.stores() }
                                    .onSuccess { list ->
                                        if (list.isEmpty()) overlay.toast(i18n("service_no_stores", state.city))
                                        else overlay.actionSheet(list.map { SheetAction(it.name, description = it.address, selected = it.id == state.store?.id) }, i18n("service_choose_store_2"))?.let { vm.pickStore(list[it]) }
                                    }
                                    .onFailure { overlay.showError(it) }
                            }
                        })
                        state.store?.place?.let { place -> ListItem(i18n("service_go_to_store"), place.address, icon = AppIcons.NAVIGATE, onClick = { navigateTo(place) }) }
                        ListItem(i18n("service_date"), state.date?.let { DateTimes.format(it) } ?: i18n("service_select"), icon = AppIcons.CALENDAR, onClick = { showDate = true })
                    }
                }
                item { AppCard(i18n("service_notes")) { AppTextArea(remark, { remark = it }, i18n("service_optional"), maxLength = 100, minHeight = 80.dp) } }
            }
            BottomActionBar(bottomInset) {
                AppButton(i18n("service_book"), Modifier.fillMaxWidth(), loading = state.submitting) {
                    scope.launch {
                        vm.submit(remark, model).onSuccess {
                            val view = overlay.confirm(i18n("service_booking_submitted"), "${it.storeName}\n${it.date} · ${it.status}", confirmText = i18n("service_view_booking"), cancelText = i18n("common_got_it"))
                            if (view) Router.replace(Pages.BOOKINGS) else Router.back()
                        }.onFailure { overlay.showError(it) }
                    }
                }
            }
        }
        CityPickerSheet(showCity, onDismiss = { showCity = false }) { path ->
            showCity = false
            path.lastOrNull()?.name?.let(vm::pickCity)
        }
        BookingDateSheet(showDate, state.date, { graph.service.storeTime.earliest(state.store?.timeZone.orEmpty()) }, onDismiss = { showDate = false }) {
            vm.pickDate(it)
            showDate = false
        }
    }
}

/** 车型 id 来自链接，太长的不是真的 */
private const val MODEL_LENGTH = 32

/** 选预约日期：门店当地的明天起 60 天内。新建和改期共用 */
@Composable
internal fun BookingDateSheet(visible: Boolean, selected: LocalDate?, earliest: () -> LocalDate, onDismiss: () -> Unit, onPick: (LocalDate) -> Unit) {
    val tomorrow = remember(visible) { earliest() }
    DatePickerSheet(visible, selected?.takeIf { it >= tomorrow } ?: tomorrow, onDismiss = onDismiss, min = tomorrow, max = tomorrow.plus(60, DateTimeUnit.DAY), onConfirm = onPick)
}
