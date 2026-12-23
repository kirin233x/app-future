package com.carai.app.core.qrcode

/** 标准里的容量表与 Reed-Solomon 纠错 */
internal object QrTables {
    // 下标 = 版本 - 1；行顺序 L / M / Q / H
    private val ECC_PER_BLOCK = arrayOf(
        intArrayOf(7, 10, 15, 20, 26, 18, 20, 24, 30, 18, 20, 24, 26, 30, 22, 24, 28, 30, 28, 28, 28, 28, 30, 30, 26, 28, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30),
        intArrayOf(10, 16, 26, 18, 24, 16, 18, 22, 22, 26, 30, 22, 22, 24, 24, 28, 28, 26, 26, 26, 26, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28),
        intArrayOf(13, 22, 18, 26, 18, 24, 18, 22, 20, 24, 28, 26, 24, 20, 30, 24, 28, 28, 26, 30, 28, 30, 30, 30, 30, 28, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30),
        intArrayOf(17, 28, 22, 16, 22, 28, 26, 26, 24, 28, 24, 28, 22, 24, 24, 30, 28, 28, 26, 28, 30, 24, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30),
    )
    private val BLOCKS = arrayOf(
        intArrayOf(1, 1, 1, 1, 1, 2, 2, 2, 2, 4, 4, 4, 4, 4, 6, 6, 6, 6, 7, 8, 8, 9, 9, 10, 12, 12, 12, 13, 14, 15, 16, 17, 18, 19, 19, 20, 21, 22, 24, 25),
        intArrayOf(1, 1, 1, 2, 2, 4, 4, 4, 5, 5, 5, 8, 9, 9, 10, 10, 11, 13, 14, 16, 17, 17, 18, 20, 21, 23, 25, 26, 28, 29, 31, 33, 35, 37, 38, 40, 43, 45, 47, 49),
        intArrayOf(1, 1, 2, 2, 4, 4, 6, 6, 8, 8, 8, 10, 12, 16, 12, 17, 16, 18, 21, 20, 23, 23, 25, 27, 29, 34, 34, 35, 38, 40, 43, 45, 48, 51, 53, 56, 59, 62, 65, 68),
        intArrayOf(1, 1, 2, 4, 4, 4, 5, 6, 8, 8, 11, 11, 16, 16, 18, 16, 19, 21, 25, 25, 25, 34, 30, 32, 35, 37, 40, 42, 45, 48, 51, 54, 57, 60, 63, 66, 70, 74, 77, 81),
    )

    /** 除去功能模块后能放数据的位数 */
    private fun rawBits(version: Int): Int {
        var bits = (16 * version + 128) * version + 64
        if (version >= 2) {
            val n = version / 7 + 2
            bits -= (25 * n - 10) * n - 55
            if (version >= 7) bits -= 36
        }
        return bits
    }

    fun dataCodewords(version: Int, ecc: QrEcc): Int =
        rawBits(version) / 8 - ECC_PER_BLOCK[ecc.ordinal][version - 1] * BLOCKS[ecc.ordinal][version - 1]

    fun alignmentPositions(version: Int): IntArray {
        if (version == 1) return IntArray(0)
        val n = version / 7 + 2
        val step = if (version == 32) 26 else (version * 4 + n * 2 + 1) / (n * 2 - 2) * 2
        val out = IntArray(n)
        out[0] = 6
        var pos = version * 4 + 10
        for (i in n - 1 downTo 1) { out[i] = pos; pos -= step }
        return out
    }

    /** 分块、各自补纠错码，再按列交错 */
    fun interleave(version: Int, ecc: QrEcc, data: ByteArray): ByteArray {
        val blocks = BLOCKS[ecc.ordinal][version - 1]
        val eccLen = ECC_PER_BLOCK[ecc.ordinal][version - 1]
        val raw = rawBits(version) / 8
        val shortCount = blocks - raw % blocks
        val shortLen = raw / blocks - eccLen
        val divisor = rsDivisor(eccLen)
        var offset = 0
        val parts = List(blocks) { i ->
            val len = shortLen + if (i < shortCount) 0 else 1
            data.copyOfRange(offset, offset + len).also { offset += len }
        }
        val eccs = parts.map { rsRemainder(it, divisor) }
        val out = ByteArray(raw)
        var k = 0
        for (i in 0..shortLen) parts.forEach { if (i < it.size) out[k++] = it[i] }
        for (i in 0 until eccLen) eccs.forEach { out[k++] = it[i] }
        return out
    }

    private fun multiply(x: Int, y: Int): Int {
        var z = 0
        for (i in 7 downTo 0) {
            z = (z shl 1) xor ((z ushr 7) * 0x11D)
            z = z xor (((y ushr i) and 1) * x)
        }
        return z
    }

    private fun rsDivisor(degree: Int): IntArray {
        val result = IntArray(degree)
        result[degree - 1] = 1
        var root = 1
        repeat(degree) {
            for (j in result.indices) {
                result[j] = multiply(result[j], root)
                if (j + 1 < degree) result[j] = result[j] xor result[j + 1]
            }
            root = multiply(root, 2)
        }
        return result
    }

    private fun rsRemainder(data: ByteArray, divisor: IntArray): ByteArray {
        val r = IntArray(divisor.size)
        for (b in data) {
            val factor = (b.toInt() and 0xFF) xor r[0]
            for (i in 0 until r.size - 1) r[i] = r[i + 1]
            r[r.size - 1] = 0
            for (i in r.indices) r[i] = r[i] xor multiply(divisor[i], factor)
        }
        return ByteArray(r.size) { r[it].toByte() }
    }
}
