package com.carai.app.core.util

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

/** 图表纵轴：取整后的范围与刻度，保证刻度是 1 / 2 / 2.5 / 5 × 10ⁿ 这类好读的数 */
class ChartScale private constructor(val min: Double, val max: Double, val step: Double) {
    /** 从小到大的刻度值 */
    val ticks: List<Double> = List(((max - min) / step + 0.5).toInt() + 1) { i -> (min + step * i).let { if (abs(it) < step / 1e6) 0.0 else it } }

    /** 值在轴上的位置，0 = 底部，1 = 顶部 */
    fun fraction(value: Double): Float = (((value - min) / (max - min)).coerceIn(0.0, 1.0)).toFloat()

    /** 刻度文字：小数位数跟随步长，过万用「万」 */
    fun label(value: Double): String =
        if (maxOf(abs(max), abs(min)) >= 10_000) (if (value == 0.0) "0" else fixed(value / 10_000, decimals(step / 10_000)) + "万")
        else fixed(value, decimals(step))

    companion object {
        /** @param includeZero 柱状图、面积图必须从 0 开始，否则长度 / 面积会误导；纯折线可以关掉 */
        fun of(values: List<Double>, tickCount: Int = 4, includeZero: Boolean = true): ChartScale {
            val valid = values.filter { !it.isNaN() && !it.isInfinite() }
            var lo = valid.minOrNull() ?: 0.0
            var hi = valid.maxOrNull() ?: 0.0
            if (includeZero) { lo = minOf(lo, 0.0); hi = maxOf(hi, 0.0) }
            if (hi == lo) hi = lo + if (lo == 0.0) 1.0 else abs(lo) * 0.1
            val step = niceStep((hi - lo) / tickCount.coerceAtLeast(1))
            val min = floor(lo / step + 1e-9) * step
            val max = ceil(hi / step - 1e-9) * step
            return ChartScale(min, if (max <= min) min + step else max, step)
        }

        private fun niceStep(raw: Double): Double {
            val base = 10.0.pow(floor(log10(raw)))
            val f = raw / base
            return base * when {
                f <= 1.0 + 1e-9 -> 1.0
                f <= 2.0 + 1e-9 -> 2.0
                f <= 2.5 + 1e-9 -> 2.5
                f <= 5.0 + 1e-9 -> 5.0
                else -> 10.0
            }
        }

        private fun decimals(step: Double): Int {
            var s = step
            var d = 0
            while (d < 4 && abs(s - floor(s + 0.5)) > 1e-6) { s *= 10; d++ }
            return d
        }

        private fun fixed(value: Double, decimals: Int): String {
            var scale = 1L
            repeat(decimals) { scale *= 10 }
            val n = floor(abs(value) * scale + 0.5).toLong()
            val frac = if (decimals == 0) "" else "." + (n % scale).toString().padStart(decimals, '0')
            return (if (value < 0 && n != 0L) "-" else "") + (n / scale) + frac
        }
    }
}
