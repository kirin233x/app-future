package com.carai.app.ui.car

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import com.carai.app.core.i18n.tr
import com.carai.app.core.paging.Paginator
import com.carai.app.core.result.flatMap
import com.carai.app.core.result.onFailure
import com.carai.app.core.result.onSuccess
import com.carai.app.core.time.DateTimes
import com.carai.app.domain.sentry.SentryEvent
import com.carai.app.domain.vehicle.SharePermission
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.BodyText
import com.carai.app.ui.common.HintText
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppImage
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.ImageGrid
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.PagingList
import com.carai.app.uikit.components.StateView
import com.carai.app.uikit.components.Tag
import com.carai.app.uikit.components.rememberResource
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.router.Router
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
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page
import kotlinx.coroutines.launch

/** 哨兵记录：停车时录到的靠近、碰撞、移动 */
@Page(Pages.SENTRY_EVENTS)
internal class SentryEventsPage : AppPage() {
    @Composable
    override fun Content() {
        val scope = rememberSafeScope()
        val list = remember { Paginator<SentryEvent>(scope, keyOf = { it.id }) { cursor, size -> graph.vehicles.currentFor(SharePermission.RECORDS).flatMap { graph.car.sentryRepository.events(it.vin, cursor, size) } } }
        LaunchedEffect(Unit) { list.refresh() }
        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(tr("哨兵记录", "Sentry events"), topInset)
            PagingList(
                list, Modifier.weight(1f), key = { it.id }, contentPadding = readablePadding(top = 12.dp, bottom = (bottomInset + 16).dp),
                verticalSpacing = 12.dp, emptyText = tr("没有异常记录\n锁车后打开哨兵模式才会录像", "No events\nTurn on Sentry Mode after locking to record"),
            ) { e ->
                AppCard(onClick = {
                    scope.launch {
                        val deleted = Router.pushForResult<Boolean>(Pages.SENTRY_EVENT, mapOf("id" to e.id)) == true
                        if (deleted) list.update { all -> all.filter { it.id != e.id } } else list.updateItem({ it.id == e.id }) { it.copy(read = true) }
                    }
                }) { EventRow(e) }
            }
        }
    }

    @Composable
    private fun EventRow(e: SentryEvent) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
            e.images.firstOrNull()?.let { AppImage(it, Modifier.width(96.dp).height(60.dp), shape = RoundedCornerShape(AppDimens.radiusSmall)) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppDimens.space1)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space2)) {
                    BodyText(e.kind.title, maxLines = 1)
                    if (!e.read) Tag(tr("新", "New"), color = if (e.kind.urgent) AppColors.danger else AppColors.brand)
                }
                HintText(DateTimes.formatMillis(e.atMillis), maxLines = 1)
                if (e.address.isNotEmpty()) HintText(e.address, maxLines = 1)
            }
        }
    }
}

/** 哨兵事件详情。参数：id。删除后把 true 交回上一页 */
@Page(Pages.SENTRY_EVENT)
internal class SentryEventPage : AppPage() {
    @Composable
    override fun Content() {
        val id = params.optString("id")
        val scope = rememberSafeScope()
        val overlay = LocalOverlay.current
        val event = rememberResource(id) { graph.vehicles.currentFor(SharePermission.RECORDS).flatMap { graph.car.sentryRepository.event(it.vin, id) } }
        fun delete() = scope.launch {
            if (!overlay.confirm(tr("删除这条记录？", "Delete this event?"), tr("截图和录像会一起删除，不能恢复", "Its images and video will be deleted too. This can't be undone."), confirmText = tr("删除", "Delete"), destructive = true)) return@launch
            overlay.withLoading { graph.vehicles.currentFor(SharePermission.RECORDS).flatMap { graph.car.sentryRepository.delete(it.vin, id) } }
                .onSuccess { Router.back(true) }.onFailure { overlay.toast(it.userMessage) }
        }
        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(tr("记录详情", "Event details"), topInset)
            StateView(event.loadState, onRetry = event::reload) {
                val e = event.value ?: return@StateView
                LazyColumn(Modifier.fillMaxSize(), contentPadding = readablePadding(top = 12.dp, bottom = (bottomInset + 16).dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    item(key = "event") {
                        AppCard(e.kind.title, subtitle = listOf(DateTimes.formatMillis(e.atMillis), e.address).filter { it.isNotEmpty() }.joinToString("\n")) {
                            Column(verticalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
                                ImageGrid(e.images, Modifier.fillMaxWidth()) { overlay.previewImages(e.images, it) }
                                if (e.videoUrl.isEmpty()) HintText(tr("没有录像，或录像已过期", "No video, or it has expired"))
                                else AppButton(tr("播放录像", "Play video"), Modifier.fillMaxWidth(), variant = ButtonVariant.Secondary, icon = AppIcons.PLAY) {
                                    Router.push(Pages.VIDEO, mapOf("url" to e.videoUrl, "title" to e.kind.title, "cover" to e.images.firstOrNull().orEmpty()))
                                }
                            }
                        }
                    }
                    item(key = "delete") { AppButton(tr("删除记录", "Delete event"), Modifier.fillMaxWidth(), variant = ButtonVariant.Danger) { delete() } }
                }
            }
        }
    }
}
