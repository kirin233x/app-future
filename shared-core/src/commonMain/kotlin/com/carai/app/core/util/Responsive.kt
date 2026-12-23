package com.carai.app.core.util

/**
 * 宽度断点（dp）。手机竖屏 [COMPACT]，折叠屏展开 / 小平板 [MEDIUM]，平板横屏 [EXPANDED]。
 * 按「容器宽度」而不是设备类型判断，分屏、折叠时自然适配。
 */
enum class WidthClass(val minWidthDp: Float) {
    COMPACT(0f), MEDIUM(600f), EXPANDED(840f);

    companion object {
        fun of(widthDp: Float): WidthClass = entries.lastOrNull { widthDp >= it.minWidthDp } ?: COMPACT
    }
}

/** 随断点变化的值；没写的档位沿用更窄一档 */
data class Responsive<T>(val compact: T, val medium: T = compact, val expanded: T = medium) {
    fun at(width: WidthClass): T = when (width) {
        WidthClass.COMPACT -> compact
        WidthClass.MEDIUM -> medium
        WidthClass.EXPANDED -> expanded
    }
}

/** 栅格计算 */
object GridMath {
    /** 每列至少 [minItem] 宽时能放几列（至少 1 列，至多 [max] 列） */
    fun columnsFor(width: Float, minItem: Float, gap: Float, max: Int = Int.MAX_VALUE): Int =
        if (minItem <= 0f) 1 else ((width + gap) / (minItem + gap)).toInt().coerceIn(1, max)

    /** 按跨列数把子项排进多行，一行放不下就换行；返回每行的子项下标。span 超出 [columns] 时按整行算 */
    fun packRows(spans: List<Int>, columns: Int): List<List<Int>> {
        val rows = mutableListOf<MutableList<Int>>()
        var used = columns
        spans.forEachIndexed { i, raw ->
            val span = raw.coerceIn(1, columns)
            if (used + span > columns) { rows += mutableListOf<Int>(); used = 0 }
            rows.last() += i
            used += span
        }
        return rows
    }
}

/** 把 [from] 位置的元素移到 [to]，其余顺序不变（拖拽排序） */
fun <T> List<T>.moved(from: Int, to: Int): List<T> =
    if (from == to || from !in indices || to !in indices) this else toMutableList().apply { add(to, removeAt(from)) }
