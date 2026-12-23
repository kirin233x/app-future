package com.carai.app.core.qrcode

/** 纠错级别：越高越耐遮挡，但码越密。中间放 logo 至少用 [Q] */
enum class QrEcc(internal val formatBits: Int) {
    /** 约 7% */ L(1),
    /** 约 15% */ M(0),
    /** 约 25% */ Q(3),
    /** 约 30% */ H(2),
}

/** 一段同行连续的深色模块：[x] [y] 起点，[length] 个模块 */
data class QrRun(val x: Int, val y: Int, val length: Int)

/** 编码结果：[size]×[size] 个模块，不含静区 */
class QrMatrix internal constructor(val version: Int, val ecc: QrEcc, val mask: Int, private val cells: Array<BooleanArray>) {
    val size: Int get() = cells.size

    fun isDark(x: Int, y: Int): Boolean = y in cells.indices && x in cells.indices && cells[y][x]

    /** 把每行相邻的深色模块合并成一段；逐模块绘制时路径数多一倍以上，且抗锯齿会留下细缝 */
    fun runs(): List<QrRun> {
        val out = ArrayList<QrRun>()
        cells.forEachIndexed { y, row ->
            var x = 0
            while (x < size) {
                if (!row[x]) { x++; continue }
                val start = x
                while (x < size && row[x]) x++
                out += QrRun(start, y, x - start)
            }
        }
        return out
    }
}
