package com.carai.app.core

import com.carai.app.core.qrcode.Code128
import com.carai.app.core.qrcode.QrEcc
import com.carai.app.core.qrcode.QrEncoder
import com.carai.app.core.util.ChartScale
import com.carai.app.core.util.WebAction
import com.carai.app.core.util.WebUrlRules
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 二维码 / 条形码、图表刻度、网页地址规则 */
class MediaUtilTest {
    /** 参考矩阵由 python `qrcode` 库生成；全部 160 种版本 × 纠错级别也逐位比对过 */
    @Test
    fun qrMatchesReference() {
        val m = assertNotNull(QrEncoder.encode("CarAI", QrEcc.M))
        assertEquals(1, m.version)
        assertEquals(MASK, m.mask)
        val rows = List(m.size) { y -> (0 until m.size).joinToString("") { x -> if (m.isDark(x, y)) "#" else "." } }
        assertEquals(REFERENCE.lines().map { it.trim() }.filter { it.isNotEmpty() }, rows)
    }

    @Test
    fun qrPicksSmallestVersion() {
        assertEquals(1, QrEncoder.encode("a".repeat(17), QrEcc.L)?.version)
        assertEquals(2, QrEncoder.encode("a".repeat(18), QrEcc.L)?.version)
        // 汉字按 UTF-8 占 3 字节
        assertEquals(QrEncoder.encode("a".repeat(30), QrEcc.Q)?.version, QrEncoder.encode("汽".repeat(10), QrEcc.Q)?.version)
        assertEquals(40, QrEncoder.encode("a".repeat(2953), QrEcc.L)?.version)
        assertNull(QrEncoder.encode("a".repeat(2954), QrEcc.L))
        assertEquals(40, QrEncoder.encode("a".repeat(1273), QrEcc.H)?.version)
        assertNull(QrEncoder.encode("a".repeat(1274), QrEcc.H))
    }

    @Test
    fun qrRunsCoverSameModules() {
        val m = assertNotNull(QrEncoder.encode("https://example.com/car?id=1", QrEcc.H))
        val covered = HashSet<Int>()
        m.runs().forEach { r -> repeat(r.length) { covered += r.y * m.size + r.x + it } }
        for (y in 0 until m.size) for (x in 0 until m.size) assertEquals(m.isDark(x, y), (y * m.size + x) in covered)
    }

    @Test
    fun code128() {
        // 每个字符 11 个单位宽，结束符 13
        assertEquals(11 * (1 + 7 + 1) + 13, Code128.encode("CAR-001")?.sum())
        assertEquals(11 * (1 + 4 + 1) + 13, Code128.encode("20260001")?.sum())
        assertNull(Code128.encode("中文"))
        assertNull(Code128.encode(""))
    }

    @Test
    fun chartScale() {
        val s = ChartScale.of(listOf(12.0, 18.6, 15.2))
        assertEquals(listOf("0", "5", "10", "15", "20"), s.ticks.map(s::label))
        assertEquals(0.5f, s.fraction(10.0))
        val dec = ChartScale.of(listOf(0.31, 0.92))
        assertEquals(listOf("0.00", "0.25", "0.50", "0.75", "1.00"), dec.ticks.map(dec::label))
        val big = ChartScale.of(listOf(38_000.0))
        assertEquals("4万", big.label(big.max))
        val neg = ChartScale.of(listOf(-8.0, 13.0))
        assertTrue(neg.min <= -8.0 && neg.max >= 13.0 && 0.0 in neg.ticks)
        // 空数据、全 0、全部相同都要有可画的范围
        listOf(emptyList(), listOf(0.0), listOf(5.0, 5.0)).forEach { assertTrue(ChartScale.of(it).run { max > min }) }
        assertTrue(ChartScale.of(listOf(98.0, 99.0), includeZero = false).min >= 97.0)
    }

    @Test
    fun webUrlRules() {
        val open = WebUrlRules()
        assertEquals(WebAction.LOAD, open.classify("https://example.com/a"))
        assertEquals(WebAction.LOAD, open.classify("HTTPS://example.com"))
        assertEquals(WebAction.BLOCKED, open.classify("http://example.com"))
        assertEquals(WebAction.LOAD, open.copy(allowHttp = true).classify("http://example.com"))
        assertEquals(WebAction.APP, open.classify("carai://post_detail?id=1"))
        assertEquals(WebAction.EXTERNAL, open.classify("tel:400"))
        listOf("javascript:alert(1)", "file:///etc/hosts", "content://x", "data:text/html,x", "intent://x", "", "https://").forEach {
            assertEquals(WebAction.BLOCKED, open.classify(it), it)
        }
        val limited = WebUrlRules(allowedHosts = listOf("example.com"))
        assertEquals(WebAction.LOAD, limited.classify("https://m.example.com:8443/x"))
        assertEquals(WebAction.EXTERNAL, limited.classify("https://badexample.com"))
        assertEquals(WebAction.EXTERNAL, limited.classify("https://example.com@evil.com/"))
        assertEquals(WebAction.EXTERNAL, limited.classify("https://evil.com\\@example.com/"))
        assertEquals(WebAction.EXTERNAL, limited.classify("https://evil.com?.example.com"))
    }

    /** 允许的域名上的文件下载，以前被当成「已经打开了」直接丢掉，用户点了没反应 */
    @Test
    fun downloadsAreHandedToTheSystem() {
        val rules = WebUrlRules(allowedHosts = listOf("example.com"))
        assertEquals(WebAction.EXTERNAL, rules.classifyHandedBack("https://example.com/manual.pdf"))
        assertEquals(WebAction.EXTERNAL, rules.classifyHandedBack("https://other.com/a.zip"))
        assertEquals(WebAction.APP, rules.classifyHandedBack("carai://post_detail?id=1"))
        listOf("blob:https://example.com/1", "file:///etc/hosts", "http://example.com/a.zip").forEach {
            assertEquals(WebAction.BLOCKED, rules.classifyHandedBack(it), it)
        }
        assertEquals(WebAction.LOAD, rules.classifyHandedBack("about:blank"))
    }

    private companion object {
        const val MASK = 2
        const val REFERENCE = """
            #######....#..#######
            #.....#...#...#.....#
            #.###.#.####..#.###.#
            #.###.#.#..##.#.###.#
            #.###.#.#...#.#.###.#
            #.....#.##.#..#.....#
            #######.#.#.#.#######
            ........#.#..........
            #.#####..###..#####..
            ....#......####...#.#
            #.##.##...#.#.##.###.
            ###.##.#..#####..####
            ##.#..#..#..#..#.#...
            ........#...#..#..#..
            #######..#.#.#..#..#.
            #.....#.#.#....#####.
            #.###.#.#..#.#..#.##.
            #.###.#.##.#####..#..
            #.###.#.##..#.##.##..
            #.....#....####..##..
            #######.##..#..##.##."""
    }
}
