package com.carai.app.core

import com.carai.app.core.time.Countdown
import com.carai.app.core.time.DurationParts
import com.carai.app.core.util.Formats
import com.carai.app.core.util.GridMath
import com.carai.app.core.util.Responsive
import com.carai.app.core.util.WidthClass
import com.carai.app.core.util.moved
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DisplayMathTest {
    private val sample = 2 * 86_400_000L + 3 * 3_600_000L + 4 * 60_000L + 5_600L

    @Test
    fun splitDuration() {
        assertEquals(DurationParts(2, 3, 4, 5, 6), Countdown.split(sample))
        assertEquals(DurationParts(0, 0, 0, 0, 0), Countdown.split(-5))
    }

    @Test
    fun formatDuration() {
        assertEquals("2天 03:04:05", Countdown.format(sample, "d天 HH:mm:ss"))
        assertEquals("51:04:05", Countdown.format(sample, "HH:mm:ss"))
        assertEquals("120:00", Countdown.format(7_200_000, "mm:ss"))
        assertEquals("05.6", Countdown.format(5_600, "ss.S"))
        assertEquals("0分9秒", Countdown.format(9_000, "m分s秒"))
        assertEquals("00:00:00", Countdown.format(-1))
    }

    @Test
    fun countdownRoundsUpAndAligns() {
        assertEquals(10_000, Countdown.ceil(9_200))
        assertEquals(9_000, Countdown.ceil(9_000))
        assertEquals(0, Countdown.ceil(0))
        assertEquals(200, Countdown.nextTick(9_200))
        assertEquals(1_000, Countdown.nextTick(9_000))
        assertEquals(50, Countdown.nextTick(9_250, 100))
        assertEquals(0, Countdown.nextTick(0))
    }

    @Test
    fun breakpoints() {
        assertEquals(WidthClass.COMPACT, WidthClass.of(393f))
        assertEquals(WidthClass.MEDIUM, WidthClass.of(600f))
        assertEquals(WidthClass.EXPANDED, WidthClass.of(1280f))
        assertEquals(WidthClass.COMPACT, WidthClass.of(-1f))
        val r = Responsive(2, medium = 3)
        assertEquals(listOf(2, 3, 3), WidthClass.entries.map(r::at))
    }

    @Test
    fun grid() {
        assertEquals(2, GridMath.columnsFor(361f, 160f, 12f))
        assertEquals(1, GridMath.columnsFor(100f, 160f, 12f))
        assertEquals(4, GridMath.columnsFor(2000f, 160f, 12f, max = 4))
        assertEquals(listOf(listOf(0, 1), listOf(2), listOf(3)), GridMath.packRows(listOf(6, 6, 8, 99), 12))
        assertEquals(emptyList(), GridMath.packRows(emptyList(), 12))
    }

    @Test
    fun moveItem() {
        assertEquals(listOf("b", "c", "a"), listOf("a", "b", "c").moved(0, 2))
        assertEquals(listOf("c", "a", "b"), listOf("a", "b", "c").moved(2, 0))
        assertEquals(listOf("a"), listOf("a").moved(0, 5))
    }

    @Test
    fun numbers() {
        assertNull(Formats.badge(0))
        assertEquals("99", Formats.badge(99))
        assertEquals("99+", Formats.badge(100))
        assertEquals("1,234,567.89", Formats.number(1234567.891, 2))
        assertEquals("-0.5", Formats.number(-0.5, 1))
        assertEquals("1234", Formats.number(1234.4, thousands = false))
    }
}
