package com.carai.app.ui.me

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import com.carai.app.core.i18n.i18n
import com.carai.app.core.paging.Paginator
import com.carai.app.core.result.onFailure
import com.carai.app.core.result.onSuccess
import com.carai.app.core.time.DateTimes
import com.carai.app.domain.user.CheckIn
import com.carai.app.domain.user.PointRecord
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.BodyText
import com.carai.app.ui.common.HintText
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.PagingList
import com.carai.app.uikit.components.Statistic
import com.carai.app.uikit.components.rememberResource
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.rememberSafeScope
import com.carai.app.uikit.window.readablePadding
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.shape.CircleShape
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page
import kotlinx.coroutines.launch

/** 我的积分：余额、签到、变动明细 */
@Page(Pages.POINTS)
internal class PointsPage : AppPage() {
    @Composable
    override fun Content() {
        val scope = rememberSafeScope()
        val assets = rememberResource(Unit) { graph.user.userRepository.assets() }
        val list = remember { Paginator<PointRecord>(scope, keyOf = { it.id }) { cursor, size -> graph.user.userRepository.pointRecords(cursor, size) } }
        val overlay = LocalOverlay.current
        val checkIn = rememberResource(Unit) { graph.user.userRepository.checkInStatus() }
        LaunchedEffect(Unit) { list.refresh() }
        fun sign() = scope.launch {
            overlay.withLoading { graph.user.userRepository.checkIn() }
                .onSuccess { checkIn.update(it); assets.reload(); list.refresh(); overlay.toastSuccess(i18n("me_checked_in", it.todayReward)) }
                // 多半是在别的设备上签过了
                .onFailure { overlay.toast(it.userMessage); checkIn.reload() }
        }
        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(i18n("me_my_points"), topInset)
            PagingList(
                list, Modifier.weight(1f), key = { it.id }, contentPadding = readablePadding(top = 12.dp, bottom = (bottomInset + 16).dp), verticalSpacing = 12.dp, emptyText = i18n("me_no_points_records"),
                header = {
                    item(key = "balance") { AppCard { Statistic(i18n("me_available_points"), assets.value?.points?.toDouble(), size = AppFonts.title * 1.6f) } }
                    // 没加载出来就不显示，不影响看积分
                    checkIn.value?.takeIf { it.rewards.isNotEmpty() }?.let { c -> item(key = "check_in") { CheckInCard(c) { sign() } } }
                },
            ) { RecordRow(it) }
        }
    }

    @Composable
    private fun CheckInCard(c: CheckIn, onSign: () -> Unit) {
        AppCard(if (c.streak > 0) i18n("me_streak", c.streak) else i18n("me_daily_check_in"), subtitle = i18n("me_streak_hint")) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppDimens.space1)) {
                c.rewards.forEachIndexed { i, n -> CheckInDay(if (i == c.todayIndex) i18n("me_today") else i18n("me_day_number", i + 1), n, c.done(i), i == c.todayIndex, Modifier.weight(1f)) }
            }
            AppButton(if (c.checkedToday) i18n("me_checked_in_today") else i18n("me_check_in_for", c.todayReward), Modifier.fillMaxWidth(), enabled = !c.checkedToday, onClick = onSign)
        }
    }

    @Composable
    private fun CheckInDay(label: String, points: Long, done: Boolean, today: Boolean, modifier: Modifier) {
        val color = if (done || today) AppColors.brand else AppColors.textSecondary
        Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(AppDimens.space1)) {
            Box(Modifier.size(36.dp).clip(CircleShape).background(if (done) AppColors.brandSoft else AppColors.subtleBg), contentAlignment = Alignment.Center) {
                if (done) AppIcon(AppIcons.CHECK, size = AppDimens.iconS, tint = color)
                else Text("+$points", color = color, fontSize = AppFonts.tiny, fontWeight = FontWeight.Medium, maxLines = 1)
            }
            Text(label, color = color, fontSize = AppFonts.tiny, maxLines = 1)
        }
    }

    @Composable
    private fun RecordRow(r: PointRecord) {
        AppCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppDimens.space1)) {
                    BodyText(r.title, maxLines = 1)
                    HintText(DateTimes.formatMillis(r.createdAtMillis), maxLines = 1)
                }
                val earned = r.points > 0
                Text(if (earned) "+${r.points}" else r.points.toString(), color = if (earned) AppColors.brand else AppColors.textPrimary, fontSize = AppFonts.title, fontWeight = FontWeight.Medium)
            }
        }
    }
}
