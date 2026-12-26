package com.carai.app.ui.service

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.tr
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
            if (!overlay.confirm(tr("取消预约？", "Cancel this booking?"), "${b.storeName}\n${b.date}", confirmText = tr("取消预约", "Cancel booking"), cancelText = tr("再想想", "Keep booking"), destructive = true)) return@launch
            overlay.withLoading { graph.service.serviceRepository.cancelBooking(b.id) }
                .onSuccess { new -> list.updateItem({ it.id == new.id }) { new }; overlay.toast(tr("已取消", "Cancelled")) }
                // 多半是状态变了，拉一次最新的
                .onFailure { overlay.toast(it.userMessage); list.refresh() }
        }
        fun move(b: Booking, date: LocalDate) = scope.launch {
            overlay.withLoading { graph.service.rescheduleBooking(b, date) }
                .onSuccess { new -> if (new != b) { list.updateItem({ it.id == new.id }) { new }; overlay.toast(tr("已改到 ${new.date}，等门店确认", "Moved to ${new.date}. Waiting for the store to confirm.")) } }
                .onFailure { overlay.toast(it.userMessage); list.refresh() }
        }
        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(tr("我的预约", "My bookings"), topInset)
            PagingList(
                list, Modifier.weight(1f), key = { it.id }, contentPadding = readablePadding(top = 12.dp, bottom = (bottomInset + 16).dp), verticalSpacing = 12.dp, emptyText = tr("还没有预约", "No bookings yet"),
            ) { b -> BookingCard(b, onMove = { moving = b }) { cancel(b) } }
        }
        BookingDateSheet(moving != null, moving?.let { DateTimes.parseLocal(it.date, DateTimes.DATE_PATTERN)?.date }, graph.clock, onDismiss = { moving = null }) { date ->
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
                if (b.storePhone.isNotEmpty()) AppButton(tr("联系门店", "Contact store"), size = ButtonSize.Small, variant = ButtonVariant.Secondary) { graph.core.system.dial(b.storePhone) }
                if (b.cancellable) {
                    AppButton(tr("取消预约", "Cancel booking"), size = ButtonSize.Small, variant = ButtonVariant.Secondary, onClick = onCancel)
                    AppButton(tr("改期", "Reschedule"), size = ButtonSize.Small, variant = ButtonVariant.Secondary, onClick = onMove)
                }
            }
        }
    }
}
