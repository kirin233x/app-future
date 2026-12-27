package com.carai.app.domain.vehicle

import com.carai.app.core.i18n.AppLanguage
import com.carai.app.core.i18n.i18n
import com.carai.app.core.time.AppClock
import com.carai.app.core.time.DateTimes
import com.carai.app.core.widget.HomeWidgetContent
import com.carai.app.core.widget.HomeWidgetService
import com.carai.app.domain.session.SessionManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlin.math.roundToInt

/**
 * 桌面小组件「车况」：当前车的续航、电量、是否上锁。
 * App 运行时车况一变就更新（[run]）；App 没运行时由系统定时触发 [refresh]，只请求车库和车况，不启动别的功能。
 */
class VehicleWidget(
    private val vehicles: VehicleManager,
    private val session: SessionManager,
    private val widgets: HomeWidgetService,
    private val language: Flow<AppLanguage>,
    private val clock: AppClock,
) {
    /** 一直运行到协程取消 */
    suspend fun run() {
        combine(session.state, vehicles.garage, vehicles.status, language) { _, _, _, _ -> content() }
            .filterNotNull().distinctUntilChanged().collect { widgets.update(ID, it) }
    }

    /** 拉一次最新车况并更新。失败时小组件保留上次的内容，上面写着更新时间 */
    suspend fun refresh() {
        if (session.isLoggedIn) {
            vehicles.refresh()
            vehicles.refreshStatus()
        }
        content()?.let { widgets.update(ID, it) }
    }

    /** null 表示车况还没加载出来，先不动小组件 */
    private fun content(): HomeWidgetContent? {
        if (!session.isLoggedIn) return hint(i18n("vehicle_widget_login"))
        val garage = vehicles.garage.value
        if (!garage.loaded) return null
        val vehicle = garage.current ?: return hint(i18n("vehicle_widget_bind"))
        if (vehicle.expired(clock.nowMillis())) return hint(i18n("vehicle_access_expired"))
        val s = vehicles.status.value?.takeIf { it.vin == vehicle.vin } ?: return null
        val energy = s.reportedAt(StatusPart.ENERGY)
        // 小组件上只有一个时间：写显示出来的内容里最早的那个
        val shownAt = listOfNotNull(energy, s.reportedAt(StatusPart.DOORS)).minOrNull() ?: s.updatedAtMillis
        return HomeWidgetContent(
            title = vehicle.name,
            value = if (energy == null) "--" else s.rangeKm.roundToInt().toString(),
            unit = "km",
            progress = if (energy == null) 0 else s.batteryPercent,
            progressText = if (energy == null) "" else "${s.batteryPercent}%",
            status = when {
                energy != null && s.charging -> i18n("vehicle_widget_charging")
                s.reportedAt(StatusPart.DOORS) == null -> ""
                s.locked -> i18n("vehicle_widget_locked")
                else -> i18n("vehicle_widget_unlocked")
            },
            footer = i18n("vehicle_widget_updated", updatedAt(shownAt)),
            link = LINK,
        )
    }

    /** 小组件可能很久不刷新，所以写具体时间，不写「刚刚」；不是今天的带上日期 */
    private fun updatedAt(ms: Long): String {
        val today = DateTimes.formatMillis(clock.nowMillis(), "MM-dd") == DateTimes.formatMillis(ms, "MM-dd")
        return DateTimes.formatMillis(ms, if (today) "HH:mm" else "MM-dd HH:mm")
    }

    private fun hint(text: String) = HomeWidgetContent(hint = text, link = LINK)

    companion object {
        const val ID = "vehicle"
        private const val LINK = "carai://home?tab=car"
    }
}
