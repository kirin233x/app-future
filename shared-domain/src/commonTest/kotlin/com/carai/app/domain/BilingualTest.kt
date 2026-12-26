package com.carai.app.domain

import com.carai.app.core.CoreGraph
import com.carai.app.core.i18n.AppLanguage
import com.carai.app.core.util.Formats
import com.carai.app.domain.message.MessageType
import com.carai.app.domain.order.OrderStatus
import com.carai.app.domain.scene.SceneSchedule
import com.carai.app.domain.vehicle.ControlCommand
import com.carai.app.domain.vehicle.VehicleFeature
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull

/** 切换语言后，业务层给出的文案立即跟着变 */
class BilingualTest {
    private val core = CoreGraph.forTest()

    /** 当前语言是进程级的，不还原会影响其它测试 */
    @AfterTest
    fun reset() = core.i18n.select(AppLanguage.ZH_HANS)

    @Test
    fun titlesFollowLanguage() {
        core.i18n.select(AppLanguage.ZH_HANS)
        assertEquals("待付款", OrderStatus.UNPAID.title)
        assertEquals("周一、三", SceneSchedule(days = listOf(1, 3)).daysText)
        assertEquals("1.2万", Formats.count(12_345))
        core.i18n.select(AppLanguage.EN)
        assertEquals("To pay", OrderStatus.UNPAID.title)
        assertEquals("Mon, Wed", SceneSchedule(days = listOf(1, 3)).daysText)
        assertEquals("12.3K", Formats.count(12_345))
    }

    @Test
    fun noChineseLeftInEnglish() {
        core.i18n.select(AppLanguage.EN)
        val texts = ControlCommand.entries.flatMap { listOf(it.label, it.warning.orEmpty()) } +
            MessageType.entries.flatMap { listOf(it.title, it.hint) } + VehicleFeature.entries.flatMap { listOf(it.label, it.description) }
        texts.forEach { t -> assertFalse(t.any { it in '\u4e00'..'\u9fff' }, t) }
    }

    /** 助手只懂中文：App 是英文时，中文口令照样能用 */
    @Test
    fun assistantUnderstandsChineseInEnglishApp() = runTest {
        core.i18n.select(AppLanguage.EN)
        val g = AppGraph(core, AppConfig(useMockApi = true))
        assertEquals("seat_heat_on", assertNotNull(g.assistant.matchExample("打开座椅加热")).name)
    }
}
