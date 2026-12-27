package com.carai.app.ui.service

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.i18n
import com.carai.app.core.paging.Paginator
import com.carai.app.core.result.onFailure
import com.carai.app.core.result.onSuccess
import com.carai.app.core.time.DateTimes
import com.carai.app.domain.service.Booking
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.BodyText
import com.carai.app.ui.common.HintText
import com.carai.app.ui.common.TitleText
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.ButtonSize
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.PagingList
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.util.rememberSafeScope
import com.carai.app.uikit.window.readablePadding
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate

/** 我的预约：保养、试驾的进度，可以改期、取消或联系门店 */
@Page(Pages.BOOKINGS)
internal class BookingsPage : AppPage() {
    @Composable
    override fun Content() {
        val overlay = LocalOverlay.current
        val scope = rememberSafeScope()
        val list = remember { Paginator<Booking>(scope, keyOf = { it.id }) { cursor, size -> graph.service.serviceRepository.bookings(cursor, size) } }
        var moving by remember { mutableStateOf<Booking?>(null) }
        LaunchedEffect(Unit) { list.refresh() }

        fun cancel(b: Booking) = scope.launch {
            if (!overlay.confirm(i18n("service_confirm_cancel_booking"), "${b.storeName}\n${b.date}", confirmText = i18n("service_cancel_booking"), cancelText = i18n("service_keep_booking"), destructive = true)) return@launch
            overlay.withLoading { graph.service.serviceRepository.cancelBooking(b.id) }
                .onSuccess { new -> list.updateItem({ it.id == new.id }) { new }; overlay.toast(i18n("common_cancelled")) }
                // 多半是状态变了，拉一次最新的
                .onFailure { overlay.showError(it); list.refresh() }
        }
        fun move(b: Booking, date: LocalDate) = scope.launch {
            overlay.withLoading { graph.service.rescheduleBooking(b, date) }
                .onSuccess { new -> if (new != b) { list.updateItem({ it.id == new.id }) { new }; overlay.toast(i18n("service_rescheduled", new.date)) } }
                .onFailure { overlay.showError(it); list.refresh() }
        }
        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(i18n("service_my_bookings"), topInset)
            PagingList(
                list, Modifier.weight(1f), key = { it.id }, contentPadding = readablePadding(top = 12.dp, bottom = (bottomInset + 16).dp), verticalSpacing = 12.dp, emptyText = i18n("service_no_bookings"),
            ) { b -> BookingCard(b, onMove = { moving = b }) { cancel(b) } }
        }
        BookingDateSheet(moving != null, moving?.let { DateTimes.parseLocal(it.date, DateTimes.DATE_PATTERN)?.date }, { graph.service.storeTime.earliest(moving?.timeZone.orEmpty()) }, onDismiss = { moving = null }) { date ->
            moving?.let { move(it, date) }
            moving = null
        }
    }

    @Composable
    private fun BookingCard(b: Booking, onMove: () -> Unit, onCancel: () -> Unit) {
        AppCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TitleText(b.type.title, Modifier.weight(1f))
                BodyText(b.status)
            }
            HintText("${b.storeName}\n${b.date}")
            if (b.cancellable || b.storePhone.isNotEmpty()) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppDimens.space2, Alignment.End)) {
                if (b.storePhone.isNotEmpty()) AppButton(i18n("service_contact_store"), size = ButtonSize.Small, variant = ButtonVariant.Secondary) { graph.core.system.dial(b.storePhone) }
                if (b.cancellable) {
                    AppButton(i18n("service_cancel_booking"), size = ButtonSize.Small, variant = ButtonVariant.Secondary, onClick = onCancel)
                    AppButton(i18n("service_reschedule"), size = ButtonSize.Small, variant = ButtonVariant.Secondary, onClick = onMove)
                }
            }
        }
    }
}
