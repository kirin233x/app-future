package com.carai.app.core.qrcode

import kotlin.math.abs

/**
 * 二维码编码（ISO/IEC 18004，纯 Kotlin）：字节模式 + UTF-8（中文可用），自动选最小版本 1–40 与最优掩码。
 * ```
 * val m = QrEncoder.encode("https://example.com/s/1", QrEcc.M)
 * ```
 */
object QrEncoder {
    /** 内容超过最大容量（L 级 2953 字节，H 级 1273 字节）时返回 null */
    fun encode(text: String, ecc: QrEcc = QrEcc.M): QrMatrix? = encode(text.encodeToByteArray(), ecc)

    fun encode(data: ByteArray, ecc: QrEcc = QrEcc.M): QrMatrix? {
        val version = (1..40).firstOrNull { v -> 4 + countBits(v) + data.size * 8 <= QrTables.dataCodewords(v, ecc) * 8 } ?: return null
        val codewords = QrTables.interleave(version, ecc, dataCodewords(data, version, ecc))
        val base = QrCanvas(version)
        base.drawFunctionPatterns()
        base.drawCodewords(codewords)
        var best: QrMatrix? = null
        var bestPenalty = Int.MAX_VALUE
        for (mask in 0..7) {
            val c = base.copy()
            c.applyMask(mask)
            c.drawFormatBits(ecc, mask)
            val p = c.penalty()
            if (p < bestPenalty) { bestPenalty = p; best = QrMatrix(version, ecc, mask, c.cells) }
        }
        return best
    }

    private fun countBits(version: Int) = if (version <= 9) 8 else 16

    /** 模式 + 长度 + 数据 + 终止符 + 填充字节 */
    private fun dataCodewords(data: ByteArray, version: Int, ecc: QrEcc): ByteArray {
        val capacity = QrTables.dataCodewords(version, ecc)
        val out = ByteArray(capacity)
        var pos = 0
        fun put(value: Int, bits: Int) {
            for (i in bits - 1 downTo 0) {
                if ((value ushr i) and 1 == 1) out[pos ushr 3] = (out[pos ushr 3].toInt() or (0x80 ushr (pos and 7))).toByte()
                pos++
            }
        }
        put(0b0100, 4)
        put(data.size, countBits(version))
        data.forEach { put(it.toInt() and 0xFF, 8) }
        pos += minOf(4, capacity * 8 - pos)
        pos = (pos + 7) / 8 * 8
        var pad = 0xEC
        while (pos < capacity * 8) { put(pad, 8); pad = pad xor (0xEC xor 0x11) }
        return out
    }
}

/** 绘制过程中的模块矩阵；[fixed] 标记定位 / 时序 / 格式等不参与掩码的功能模块 */
private class QrCanvas(val version: Int, val cells: Array<BooleanArray>, private val fixed: Array<BooleanArray>) {
    constructor(version: Int) : this(version, Array(version * 4 + 17) { BooleanArray(version * 4 + 17) }, Array(version * 4 + 17) { BooleanArray(version * 4 + 17) })

    private val size = cells.size

    fun copy() = QrCanvas(version, Array(size) { cells[it].copyOf() }, fixed)

    private fun setFixed(x: Int, y: Int, dark: Boolean) {
        cells[y][x] = dark
        fixed[y][x] = true
    }

    fun drawFunctionPatterns() {
        for (i in 0 until size) { setFixed(6, i, i % 2 == 0); setFixed(i, 6, i % 2 == 0) }
        drawFinder(3, 3); drawFinder(size - 4, 3); drawFinder(3, size - 4)
        val align = QrTables.alignmentPositions(version)
        val last = align.lastIndex
        for (i in align.indices) for (j in align.indices) {
            // 三个角被定位图案占用
            if ((i == 0 && j == 0) || (i == 0 && j == last) || (i == last && j == 0)) continue
            for (dy in -2..2) for (dx in -2..2) setFixed(align[i] + dx, align[j] + dy, maxOf(abs(dx), abs(dy)) != 1)
        }
        drawFormatBits(QrEcc.L, 0) // 先占位，掩码确定后再写真实值
        drawVersion()
    }

    private fun drawFinder(cx: Int, cy: Int) {
        for (dy in -4..4) for (dx in -4..4) {
            val x = cx + dx
            val y = cy + dy
            if (x !in 0 until size || y !in 0 until size) continue
            val d = maxOf(abs(dx), abs(dy))
            setFixed(x, y, d != 2 && d != 4)
        }
    }

    fun drawFormatBits(ecc: QrEcc, mask: Int) {
        val data = (ecc.formatBits shl 3) or mask
        var rem = data
        repeat(10) { rem = (rem shl 1) xor ((rem ushr 9) * 0x537) }
        val bits = ((data shl 10) or rem) xor 0x5412
        fun bit(i: Int) = (bits ushr i) and 1 == 1
        for (i in 0..5) setFixed(8, i, bit(i))
        setFixed(8, 7, bit(6)); setFixed(8, 8, bit(7)); setFixed(7, 8, bit(8))
        for (i in 9..14) setFixed(14 - i, 8, bit(i))
        for (i in 0..7) setFixed(size - 1 - i, 8, bit(i))
        for (i in 8..14) setFixed(8, size - 15 + i, bit(i))
        setFixed(8, size - 8, true)
    }

    private fun drawVersion() {
        if (version < 7) return
        var rem = version
        repeat(12) { rem = (rem shl 1) xor ((rem ushr 11) * 0x1F25) }
        val bits = (version shl 12) or rem
        for (i in 0..17) {
            val dark = (bits ushr i) and 1 == 1
            val a = size - 11 + i % 3
            val b = i / 3
            setFixed(a, b, dark)
            setFixed(b, a, dark)
        }
    }

    /** 从右下角开始两列一组蛇形填充 */
    fun drawCodewords(data: ByteArray) {
        var i = 0
        var right = size - 1
        while (right >= 1) {
            if (right == 6) right = 5
            for (vert in 0 until size) for (j in 0..1) {
                val x = right - j
                val upward = (right + 1) and 2 == 0
                val y = if (upward) size - 1 - vert else vert
                if (!fixed[y][x] && i < data.size * 8) {
                    cells[y][x] = (data[i ushr 3].toInt() ushr (7 - (i and 7))) and 1 == 1
                    i++
                }
            }
            right -= 2
        }
    }

    fun applyMask(mask: Int) {
        for (y in 0 until size) for (x in 0 until size) {
            if (fixed[y][x]) continue
            val invert = when (mask) {
                0 -> (x + y) % 2 == 0
                1 -> y % 2 == 0
                2 -> x % 3 == 0
                3 -> (x + y) % 3 == 0
                4 -> (x / 3 + y / 2) % 2 == 0
                5 -> x * y % 2 + x * y % 3 == 0
                6 -> (x * y % 2 + x * y % 3) % 2 == 0
                else -> ((x + y) % 2 + x * y % 3) % 2 == 0
            }
            if (invert) cells[y][x] = !cells[y][x]
        }
    }

    /** 标准的四条罚分规则，分越低越容易被扫出来 */
    fun penalty(): Int {
        var score = 0
        var dark = 0
        for (line in 0 until size) {
            score += linePenalty { cells[line][it] } + linePenalty { cells[it][line] }
            dark += cells[line].count { it }
        }
        for (y in 0 until size - 1) for (x in 0 until size - 1) {
            val c = cells[y][x]
            if (c == cells[y][x + 1] && c == cells[y + 1][x] && c == cells[y + 1][x + 1]) score += 3
        }
        val total = size * size
        score += abs(dark * 20 - total * 10) / total * 10
        return score
    }

    private inline fun linePenalty(at: (Int) -> Boolean): Int {
        var score = 0
        var run = 1
        for (i in 1 until size) {
            if (at(i) == at(i - 1)) {
                run++
                if (run == 5) score += 3 else if (run > 5) score++
            } else run = 1
        }
        // 类似定位图案的 1:1:3:1:1 且一侧有 4 个空白
        for (i in 0..size - 11) {
            var bits = 0
            for (k in 0 until 11) bits = (bits shl 1) or (if (at(i + k)) 1 else 0)
            if (bits == 0b10111010000 || bits == 0b00001011101) score += 40
        }
        return score
    }
}
