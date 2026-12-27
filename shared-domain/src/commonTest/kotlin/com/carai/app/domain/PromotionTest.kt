package com.carai.app.domain

import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.storage.InMemoryFileSystem
import com.carai.app.core.storage.InMemoryKeyValueStore
import com.carai.app.core.time.FixedClock
import com.carai.app.domain.promotion.Promotion
import com.carai.app.domain.promotion.PromotionCenter
import com.carai.app.domain.promotion.PromotionRepository
import com.carai.app.domain.promotion.Promotions
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PromotionTest {
    private var backend: AppResult<Promotions> = AppResult.Success(Promotions())
    private val promotionRepository = object : PromotionRepository { override suspend fun list() = backend }
    private val kv = InMemoryKeyValueStore()
    private val files = InMemoryFileSystem()
    private val clock = FixedClock(Instant.fromEpochMilliseconds(START))
    private val downloads = mutableListOf<String>()
    private var downloadWorks = true

    /** 每次相当于重新启动 App */
    private fun launch() = PromotionCenter(promotionRepository, kv, files, clock) { url, path ->
        downloads += url
        if (downloadWorks) AppResult.Success(path).also { files.writeText(path, url) }
        else AppResult.Failure(AppError.Network("断了")).also { files.writeText(path, "半张") }
    }

    private suspend fun PromotionCenter.finishStartup() = apply { refresh(); prepareSplashImages() }
    private fun splash(vararg p: Promotion) { backend = AppResult.Success(Promotions(splash = p.toList())) }
    private fun popups(vararg p: Promotion) { backend = AppResult.Success(Promotions(popups = p.toList())) }

    @Test
    fun splashShowsOnTheNextLaunchFromTheDownloadedImage() = runTest {
        splash(Promotion("a", "u1"))
        val first = launch()
        assertNull(first.takeSplash(), "第一次启动还没有图")
        first.finishStartup()
        assertNull(first.takeSplash(), "下载完也不在这次启动中途弹出来")

        val second = launch()
        val content = assertNotNull(second.takeSplash())
        assertEquals("u1", files.readText(content.imagePath))
        assertNull(second.takeSplash(), "一次启动只有一次")
        assertNull(launch().takeSplash(), "默认一天一次")
        clock.advanceMillis(24 * HOUR)
        assertNotNull(launch().takeSplash())
    }

    @Test
    fun aBrokenDownloadIsNeverShown() = runTest {
        splash(Promotion("a", "u1"))
        downloadWorks = false
        launch().finishStartup()
        assertNull(launch().takeSplash())
        downloadWorks = true
        launch().finishStartup()
        assertNotNull(launch().takeSplash())
        launch().finishStartup()
        assertEquals(2, downloads.size, "下好的不重复下")
    }

    /** 连着要登录的 Wi-Fi 时，下载会「成功」，内容却是登录页 */
    @Test
    fun aFileWithTheWrongSizeIsNeverShown() = runTest {
        splash(Promotion("a", "u1", imageBytes = 9_999))
        launch().finishStartup()
        assertNull(launch().takeSplash())
        splash(Promotion("a", "u1", imageBytes = 2))
        launch().finishStartup()
        assertNotNull(launch().takeSplash())
    }

    @Test
    fun onlyActiveOnesAreShownInOrder() = runTest {
        splash(
            Promotion("over", "u1", endMs = START), Promotion("soon", "u2", startMs = START + HOUR),
            Promotion("now", "u3", endMs = START + 2 * HOUR), Promotion("later", "u4"),
        )
        launch().finishStartup()
        assertTrue("u1" !in downloads && "u2" in downloads, "没开始的先下好，过期的不下")
        assertEquals("now", launch().takeSplash()?.promotion?.id)
        clock.advanceMillis(HOUR)
        assertEquals("soon", launch().takeSplash()?.promotion?.id)
    }

    @Test
    fun removedOnesDisappearWithTheirImages() = runTest {
        splash(Promotion("a", "u1"))
        launch().finishStartup()
        splash()
        launch().finishStartup()
        assertNull(launch().takeSplash())
        assertTrue(files.list(files.cacheDir + "/splash").isEmpty())
    }

    @Test
    fun popupStopsAtTheLimitAndFollowsTheServer() = runTest {
        popups(Promotion("p", "u", maxTimes = 2, intervalHours = 0), Promotion("next", "u"))
        repeat(2) {
            val center = launch().apply { refresh() }
            val p = assertNotNull(center.popup.value)
            assertEquals("p", p.id)
            assertTrue(center.canShow(p))
            center.onPopupShown(p)
            assertEquals(p, center.popup.value, "正在显示时不能清掉")
            center.onPopupClosed()
            assertNull(center.popup.value)
        }
        assertFalse(launch().canShow(Promotion("p", "u", maxTimes = 2, intervalHours = 0)), "排队等到次数用完了")
        assertEquals("next", launch().apply { refresh() }.popup.value?.id)
        backend = AppResult.Failure(AppError.Network("断网"))
        assertNull(launch().apply { refresh() }.popup.value, "拉不到最新的就不弹")
    }

    private companion object {
        const val START = 1_000_000_000_000L
        const val HOUR = 3_600_000L
    }
}
