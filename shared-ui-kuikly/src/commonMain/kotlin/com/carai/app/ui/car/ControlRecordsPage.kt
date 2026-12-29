package com.carai.app.ui.car

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import com.carai.app.core.i18n.i18n
import com.carai.app.core.paging.Paginator
import com.carai.app.core.time.DateTimes
import com.carai.app.domain.vehicle.CommandRecord
import com.carai.app.domain.vehicle.CommandState
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.BodyText
import com.carai.app.ui.common.HintText
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.PagingList
import com.carai.app.uikit.components.Tag
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.util.rememberSafeScope
import com.carai.app.uikit.window.readablePadding
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page

/** 控车记录：当前车辆什么时候、被谁操作过，失败的带原因 */
@Page(Pages.CONTROL_RECORDS)
internal class ControlRecordsPage : AppPage() {
    @Composable
    override fun Content() {
        val scope = rememberSafeScope()
        val list = remember { Paginator<CommandRecord>(scope, keyOf = { it.id }) { cursor, size -> graph.vehicles.commandRecords(cursor, size) } }
        LaunchedEffect(Unit) { list.refresh() }
        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(i18n("car_control_history"), topInset)
            Box(Modifier.padding(readablePadding(top = 12.dp))) { UnlockNoticeSetting(graph) }
            PagingList(
                list, Modifier.weight(1f), key = { it.id }, contentPadding = readablePadding(top = 12.dp, bottom = (bottomInset + 16).dp),
                verticalSpacing = 12.dp, emptyText = i18n("car_no_control_history"),
            ) { RecordRow(it) }
        }
    }

    @Composable
    private fun RecordRow(r: CommandRecord) {
        AppCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppDimens.space1)) {
                    BodyText(r.command?.label ?: i18n("car_other_action"), maxLines = 1)
                    HintText(listOf(DateTimes.formatMillis(r.createdAtMillis), r.operator).filter { it.isNotEmpty() }.joinToString(" · "), maxLines = 1)
                    if (r.state == CommandState.FAILED && r.message.isNotEmpty()) HintText(r.message)
                }
                when (r.state) {
                    CommandState.SUCCESS -> Tag(i18n("car_succeeded"), color = AppColors.success)
                    CommandState.FAILED -> Tag(i18n("car_failed"), color = AppColors.danger)
                    CommandState.PENDING -> Tag(i18n("car_in_progress"))
                }
            }
        }
    }
}
