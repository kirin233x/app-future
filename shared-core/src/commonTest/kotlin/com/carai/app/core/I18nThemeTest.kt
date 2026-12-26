package com.carai.app.core

import com.carai.app.core.i18n.AppLanguage
import com.carai.app.core.i18n.I18n
import com.carai.app.core.i18n.LocaleFormats
import com.carai.app.core.i18n.i18n
import com.carai.app.core.i18n.i18nZh
import com.carai.app.core.result.AppError
import com.carai.app.core.storage.InMemoryKeyValueStore
import com.carai.app.core.theme.FontSizeMode
import com.carai.app.core.theme.ThemeManager
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class I18nThemeTest {
    /** AppLocale 是全局的，还原成默认语言，避免影响其它测试 */
    @AfterTest
    fun reset() {
        I18n(InMemoryKeyValueStore(), "").select(AppLanguage.ZH_HANS)
    }

    @Test
    fun matchesSystemLanguage() {
        mapOf("" to "zh-Hans", "zh_CN" to "zh-Hans", "zh-Hant-TW" to "zh-Hans", "en-US" to "en", "fr" to "en")
            .forEach { (sys, tag) -> assertEquals(tag, AppLanguage.match(sys).tag, sys) }
    }

    @Test
    fun selectionPersistsAndOverridesSystem() {
        val kv = InMemoryKeyValueStore()
        val i18n = I18n(kv, "zh-Hans-CN")
        i18n.select(AppLanguage.EN)
        i18n.onSystemLanguageChanged("zh-CN")
        assertEquals(AppLanguage.EN, i18n.language.value)
        assertEquals("en,zh-Hans;q=0.8", i18n.acceptLanguage)
        assertEquals("Request failed (404)", AppError.Http(404, "").userMessage)
        assertEquals(AppLanguage.EN, I18n(kv, "zh").language.value)
        i18n.select(null)
        assertEquals(AppLanguage.ZH_HANS, i18n.language.value)
        i18n.onSystemLanguageChanged("en-GB")
        assertEquals(AppLanguage.EN, i18n.language.value)
    }

    @Test
    fun remoteTextsFallBackAndPersist() {
        val kv = InMemoryKeyValueStore()
        val i18n = I18n(kv, "en")
        assertEquals("Sale", i18n.remote.text("promo", "Sale"))
        i18n.remote.update(AppLanguage.EN, mapOf("promo" to "Hi {name}, {n} left"))
        assertEquals("Hi Tom, {n} left", I18n(kv, "en").remote.text("promo", "Sale", "name" to "Tom"))
        i18n.select(AppLanguage.ZH_HANS)
        assertEquals("活动", i18n.remote.text("promo", "活动"))
    }

    @Test
    fun findsTextByIdInCurrentLanguage() {
        val i18n = I18n(InMemoryKeyValueStore(), "en")
        assertEquals(listOf("1 day", "3 days"), listOf(1, 3).map { i18n("ui_day_count", it) })
        assertEquals("共 3 天", i18nZh("ui_day_count", 3))
        i18n.select(AppLanguage.ZH_HANS)
        assertEquals("共 1 天", i18n("ui_day_count", 1))
        assertEquals("no_such_id", i18n("no_such_id"))
    }

    @Test
    fun formatsPerLanguage() {
        val tz = TimeZone.UTC
        val now = Instant.parse("2026-12-10T12:00:00Z")
        val zh = LocaleFormats.of(AppLanguage.ZH_HANS)
        val en = LocaleFormats.of(AppLanguage.EN)
        val yesterday = Instant.parse("2026-12-09T08:30:00Z")
        assertEquals("2026年12月9日", zh.date(yesterday, tz)); assertEquals("Dec 9, 2026", en.date(yesterday, tz))
        assertEquals("昨天 08:30", zh.relative(yesterday, now, tz)); assertEquals("Yesterday 08:30", en.relative(yesterday, now, tz))
        assertEquals("5 min ago", en.relative(Instant.parse("2026-12-10T11:55:00Z"), now, tz))
        assertEquals("Mar 1, 08:30", en.relative(Instant.parse("2026-03-01T08:30:00Z"), now, tz))
        assertEquals("Mar 1, 2025", en.relative(Instant.parse("2025-03-01T08:30:00Z"), now, tz))
        assertEquals("2026-12-11 12:00", zh.relative(Instant.parse("2026-12-11T12:00:00Z"), now, tz))
        assertEquals("Wed", en.weekday(DayOfWeek.WEDNESDAY))
        assertEquals("1.2万", zh.count(12_345))
        assertEquals(listOf("999", "1K", "12.3K", "1M", "2.5M"), listOf(999L, 1000, 12_345, 999_999, 2_500_000).map { en.count(it) })
        assertEquals("-1,234.50", en.number(-1234.5, 2)); assertEquals("0", en.number(-0.2))
    }

    @Test
    fun fontScaleIsCappedAndPersisted() {
        val kv = InMemoryKeyValueStore()
        val t = ThemeManager(kv, systemDark = false, systemFontScale = 2f)
        assertEquals(1.3f, t.fontScale.value)
        t.onSystemFontScaleChanged(0.5f)
        assertEquals(0.85f, t.fontScale.value)
        t.setFontSize(FontSizeMode.LARGE)
        t.onSystemFontScaleChanged(1f)
        assertEquals(1.15f, t.fontScale.value)
        t.setSkin("teal")
        val again = ThemeManager(kv, false)
        assertEquals(FontSizeMode.LARGE, again.fontSize.value); assertEquals("teal", again.skin.value)
    }
}
