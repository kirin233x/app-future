package com.carai.app.core

import com.carai.app.core.util.WidthClass
import com.carai.app.core.window.HeightClass
import com.carai.app.core.window.HingeState
import com.carai.app.core.window.NavPlacement
import com.carai.app.core.window.Posture
import com.carai.app.core.window.WindowInfo
import com.carai.app.core.window.WindowRect
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WindowInfoTest {
    private val duoOpen = WindowInfo(890f, 626f, HingeState.OPEN)

    @Test
    fun navigationFollowsTheWindow() {
        assertEquals(NavPlacement.BOTTOM, WindowInfo.Phone.navPlacement)
        assertEquals(NavPlacement.BOTTOM, WindowInfo(466f, 678f, HingeState.CLOSED).navPlacement)
        assertEquals(NavPlacement.RAIL, duoOpen.navPlacement)
        // 手机横屏：宽度够不够都用侧边，留高度给内容
        assertEquals(NavPlacement.RAIL, WindowInfo(568f, 320f).navPlacement)
        assertEquals(WidthClass.EXPANDED, duoOpen.widthClass)
        assertEquals(HeightClass.MEDIUM, duoOpen.heightClass)
    }

    @Test
    fun postureNeedsHalfOpen() {
        val vertical = WindowRect(435f, 0f, 20f, 626f)
        assertEquals(Posture.FLAT, duoOpen.copy(crease = vertical).posture)
        assertEquals(Posture.BOOK, duoOpen.copy(hinge = HingeState.HALF_OPEN, crease = vertical).posture)
        assertEquals(Posture.TABLETOP, WindowInfo(393f, 852f, HingeState.HALF_OPEN, WindowRect(0f, 420f, 393f, 0f)).posture)
        // 没有折痕位置：竖着拿按书本，横着拿按桌面
        assertEquals(Posture.BOOK, WindowInfo(700f, 800f, HingeState.HALF_OPEN).posture)
        assertEquals(Posture.TABLETOP, WindowInfo(800f, 700f, HingeState.HALF_OPEN).posture)
    }

    @Test
    fun splitAvoidsCreaseEvenAfterRail() {
        val book = WindowInfo(890f, 626f, HingeState.HALF_OPEN, WindowRect(435f, 0f, 20f, 626f)).inset(left = 80f)
        assertEquals(810f, book.widthDp)
        assertEquals(355f to 20f, book.splitAt(0.4f))
        // 折痕太靠边（分屏后）时忽略
        assertEquals(400f to 0f, WindowInfo(1000f, 626f, HingeState.HALF_OPEN, WindowRect(100f, 0f, 20f, 626f)).splitAt(0.4f))
        assertEquals(400f to 0f, WindowInfo(1000f, 626f).splitAt(0.4f))
    }

    @Test
    fun readableWidth() {
        assertEquals(16f, WindowInfo.Phone.sidePadding(640f))
        assertEquals(125f, duoOpen.sidePadding(640f))
        assertTrue(duoOpen.inset(left = 80f).canSplit)
        assertFalse(WindowInfo.Phone.canSplit)
        assertEquals(400f to 10f, WindowInfo(700f, 800f, HingeState.HALF_OPEN, WindowRect(0f, 400f, 700f, 10f)).foldAt())
    }
}
