package com.carai.app.ui.car

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.carai.app.core.i18n.i18n
import com.carai.app.core.time.DateTimes
import com.carai.app.domain.AppGraph
import com.carai.app.domain.config.Flags
import com.carai.app.domain.vehicle.DiagnosisSkill
import com.carai.app.domain.vehicle.NoticeFeedback
import com.carai.app.domain.vehicle.UnlockNotice
import com.carai.app.ui.common.BodyText
import com.carai.app.ui.common.HintText
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppIconButton
import com.carai.app.uikit.components.AppSwitch
import com.carai.app.uikit.components.ButtonSize
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.CellGroup
import com.carai.app.uikit.components.ListItem
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.ExperimentalLayoutApi
import com.tencent.kuikly.compose.foundation.layout.FlowRow
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier

/** 解锁连续失败的提醒。规则在 domain 的 `UnlockNoticeCenter` */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun UnlockNoticeCard(graph: AppGraph, n: UnlockNotice) {
    val center = graph.car.unlockNotice
    val times = n.failedAt.joinToString(" / ") { DateTimes.formatMillis(it, "HH:mm") }
    AppCard {
        Column(verticalArrangement = Arrangement.spacedBy(AppDimens.space2)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space2)) {
                AppIcon(AppIcons.WARNING, size = AppDimens.iconL, tint = AppColors.warning)
                BodyText(i18n("car_notice_title", n.failedAt.size), Modifier.weight(1f))
                AppIconButton(AppIcons.CLOSE, i18n("ui_close")) { center.close() }
            }
            HintText(n.cause?.let { i18n("car_notice_known", it.text) } ?: i18n("car_notice_unknown"))
            HintText(i18n("car_notice_evidence", times))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(AppDimens.space2), verticalArrangement = Arrangement.spacedBy(AppDimens.space2)) {
                // 只填好问题，由用户自己发出
                NoticeButton(i18n("car_notice_check"), ButtonVariant.Primary) { Router.push(Pages.ASSISTANT, mapOf("q" to DiagnosisSkill.ASK_LATEST)) }
                NoticeButton(i18n("car_notice_solved")) { center.feedback(NoticeFeedback.SOLVED) }
                NoticeButton(i18n("car_notice_unsolved")) {
                    center.feedback(NoticeFeedback.UNSOLVED)
                    Router.push(Pages.FEEDBACK, mapOf("content" to i18n("car_notice_draft", times)))
                }
                NoticeButton(i18n("car_notice_wrong")) { center.feedback(NoticeFeedback.WRONG) }
                NoticeButton(i18n("car_notice_stop")) { center.setEnabled(false) }
            }
        }
    }
}

@Composable
private fun NoticeButton(text: String, variant: ButtonVariant = ButtonVariant.Secondary, onClick: () -> Unit) = AppButton(text, variant = variant, size = ButtonSize.Small, onClick = onClick)

/** 提醒的开关，默认关 */
@Composable
internal fun UnlockNoticeSetting(graph: AppGraph) {
    val values by graph.remoteConfig.values.collectAsState()
    if (!remember(values) { graph.remoteConfig[Flags.UNLOCK_NOTICE] }) return
    val on by graph.car.unlockNotice.enabled.collectAsState()
    CellGroup {
        ListItem(
            i18n("car_notice_setting"), icon = AppIcons.BELL, subtitle = i18n("car_notice_setting_hint"), showArrow = false,
            trailing = { AppSwitch(on, graph.car.unlockNotice::setEnabled, label = i18n("car_notice_setting")) },
        )
    }
}
