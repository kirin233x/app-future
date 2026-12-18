package com.carai.app.core

import com.carai.app.core.storage.InMemoryKeyValueStore
import com.carai.app.core.storage.boolean
import com.carai.app.core.storage.getObject
import com.carai.app.core.storage.int
import com.carai.app.core.storage.putObject
import com.carai.app.core.time.DateTimes
import com.carai.app.core.util.Ids
import com.carai.app.core.util.Validators
import com.carai.app.core.util.ellipsize
import com.carai.app.core.util.format
import com.carai.app.core.util.maskPhone
import com.carai.app.core.util.toChineseShort
import com.carai.app.core.util.toReadableSize
import com.carai.app.core.util.withThousands
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.serialization.Serializable
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class KvTimeUtilTest {
    @Serializable
    data class Profile(val name: String, val age: Int)

    class Prefs(kv: com.carai.app.core.storage.KeyValueStore) {
        var dark by kv.boolean("dark")
        var tab by kv.int("tab", 1)
    }

    @Test
    fun kvTypedAndObjects() {
        val kv = InMemoryKeyValueStore()
        val prefs = Prefs(kv)
        assertEquals(1, prefs.tab)
        prefs.dark = true
        prefs.tab = 3
        assertTrue(Prefs(kv).dark)
        assertEquals(3, Prefs(kv).tab)
        kv.putObject("p", Profile("a", 3))
        assertEquals(Profile("a", 3), kv.getObject<Profile>("p"))
        kv.putString("broken", "{")
        assertNull(kv.getObject<Profile>("broken"))
        kv.remove("p")
        assertFalse(kv.contains("p"))
    }

    @Test
    fun dateFormatParseRelative() {
        val tz = TimeZone.of("Asia/Shanghai")
        val t = Instant.parse("2026-12-10T00:30:05.123Z") // 08:30:05 +08
        assertEquals("2026-12-10 08:30:05", DateTimes.format(t, tz = tz))
        assertEquals("26/12/10 8:30:05.123", DateTimes.format(t, "yy/MM/dd H:mm:ss.SSS", tz))
        assertEquals("12月10日 周四", DateTimes.format(t, "MM月dd日", tz) + " 周四")
        assertEquals(t.toEpochMilliseconds() - 123, DateTimes.parse("2026-12-10 08:30:05", tz = tz)?.toEpochMilliseconds())
        assertNull(DateTimes.parse("2026-12-10", tz = tz))
        assertNull(DateTimes.parse("garbage", tz = tz))

        val now = Instant.parse("2026-12-10T04:00:00Z") // 12:00 +08
        assertEquals("刚刚", DateTimes.relative(Instant.parse("2026-12-10T03:59:30Z"), now, tz))
        assertEquals("5分钟前", DateTimes.relative(Instant.parse("2026-12-10T03:55:00Z"), now, tz))
        assertEquals("08:30", DateTimes.relative(t, now, tz))
        assertEquals("昨天 08:30", DateTimes.relative(Instant.parse("2026-12-09T00:30:00Z"), now, tz))
        assertEquals("03-01 08:30", DateTimes.relative(Instant.parse("2026-03-01T00:30:00Z"), now, tz))
        assertEquals("2025-03-01", DateTimes.relative(Instant.parse("2025-03-01T00:30:00Z"), now, tz))
        assertEquals("01:05", DateTimes.formatDuration(65_000))
        assertEquals("1:02:05", DateTimes.formatDuration(3_725_000))
        assertEquals(1, DateTimes.daysBetween(Instant.parse("2026-12-09T15:00:00Z"), Instant.parse("2026-12-09T17:00:00Z"), tz))
    }

    @Test
    fun utils() {
        assertEquals("138****5678", "13812345678".maskPhone())
        assertEquals("abc…", "abcdefg".ellipsize(4))
        assertEquals("3.14", 3.14159.format(2))
        assertEquals("-0.50", (-0.5).format(2))
        assertEquals("2", 1.6.format(0))
        assertEquals("1,234,567", 1234567L.withThousands())
        assertEquals("1.5 KB", 1536L.toReadableSize())
        assertEquals("1.2万", 12345L.toChineseShort())
        assertTrue(Validators.isMobile("13812345678"))
        assertFalse(Validators.isMobile("12812345678"))
        assertTrue(Validators.isEmail("a.b+c@x-y.com"))
        assertTrue(Validators.isSmsCode("123456"))
        val id = Ids.uuid()
        assertEquals(36, id.length)
        assertEquals('4', id[14])
    }
}
