package com.carai.app.domain.assistant.understand

import kotlin.math.exp

/** 识别结果。[intent] 为 null 表示不是任何功能（闲聊、否定句、问用法） */
data class Understanding(val intent: String?, val confidence: Float, val slots: Map<String, String> = emptyMap())

/** 本地意图识别。换更大的模型（如用 ONNX 跑 RBT3）时实现这个接口即可 */
interface IntentModel {
    fun understand(text: String): Understanding
    /** 模型认识的全部意图，不含 none；用来检查语料和注册的功能是否对得上 */
    val intents: List<String>
}

/**
 * 纯 Kotlin 推理：字向量 → 线性层 → 三层膨胀卷积（残差）→ 意图分类 + 逐字槽位标注。
 * 结构与训练端 `TinyIntentNet` 一一对应，三端同一份代码，不依赖任何推理引擎，也不联网。
 *
 * 权重是 8 位整数，每个输出通道一个缩放系数；参与计算的部分在构造时还原成浮点，字向量用到才还原。
 */
class TinyIntentModel(private val weights: IntentWeights) : IntentModel {
    override val intents: List<String> = weights.intents.drop(1)

    private val ids = HashMap<Char, Int>().also { m -> weights.chars.forEachIndexed { i, c -> m[c] = i + CHAR_OFFSET } }
    private val hidden = weights.proj.rows

    override fun understand(text: String): Understanding {
        val input = IntentText.normalize(text).take(IntentText.MAX_LEN)
        if (input.isBlank()) return Understanding(null, 1f)
        var x = Array(input.length) { i -> embed(input[i]).let(weights.proj::apply).also(::relu) }
        weights.convs.forEachIndexed { layer, conv -> x = convolve(x, conv, dilation = 1 shl layer) }

        val pooled = FloatArray(hidden * 2)
        for (h in 0 until hidden) {
            var top = Float.NEGATIVE_INFINITY
            var sum = 0f
            for (row in x) { sum += row[h]; if (row[h] > top) top = row[h] }
            pooled[h] = top
            pooled[hidden + h] = sum / x.size
        }
        val probs = softmax(weights.intent.apply(pooled))
        val best = probs.indices.maxBy { probs[it] }
        if (best == 0) return Understanding(null, probs[0])

        val seq = FloatArray(hidden * 2)
        pooled.copyInto(seq, hidden, 0, hidden)
        val tags = x.map { row ->
            row.copyInto(seq)
            weights.slot.apply(seq).let { s -> s.indices.maxBy { s[it] } }
        }
        return Understanding(weights.intents[best], probs[best], slotsOf(text, tags, weights.intentSlots[best]))
    }

    private fun embed(c: Char): FloatArray = weights.embedding.row(ids[c] ?: UNKNOWN)

    /** 卷积核 3、补零，残差相加 */
    private fun convolve(x: Array<FloatArray>, conv: List<Matrix>, dilation: Int): Array<FloatArray> = Array(x.size) { t ->
        val out = FloatArray(hidden)
        conv.forEachIndexed { k, m -> x.getOrNull(t + (k - 1) * dilation)?.let { m.addTo(out, it) } }
        for (h in 0 until hidden) out[h] = x[t][h] + (out[h] + conv[0].bias[h]).coerceAtLeast(0f)
        out
    }

    /** BIO 标签 → 槽位原文。只保留 [wanted]；同名槽位取第一段；自由文本取首尾标注之间的整段 */
    private fun slotsOf(text: String, tags: List<Int>, wanted: Set<String>): Map<String, String> {
        val spans = LinkedHashMap<String, IntRange>()
        tags.forEachIndexed { i, tag ->
            val label = weights.slots[tag]
            val name = label.substringAfter('-')
            if (label == "O" || name !in wanted) return@forEachIndexed
            val known = spans[name]
            when {
                known == null -> spans[name] = i..i
                name == FREE_TEXT || (known.last == i - 1 && label.startsWith("I")) -> spans[name] = known.first..i
            }
        }
        return spans.mapValues { (_, r) ->
            // 标到了截断处的长文本：后面的内容一起带上
            text.substring(r.first, if (r.last == IntentText.MAX_LEN - 1) text.length else r.last + 1).trim()
        }
    }

    private fun relu(v: FloatArray) { for (i in v.indices) if (v[i] < 0f) v[i] = 0f }

    private fun softmax(v: FloatArray): FloatArray {
        val top = v.max()
        val e = FloatArray(v.size) { exp(v[it] - top) }
        val sum = e.sum()
        return FloatArray(v.size) { e[it] / sum }
    }

    private companion object {
        /** 0 = 补位，1 = 未知字 */
        const val CHAR_OFFSET = 2
        const val UNKNOWN = 1
        const val FREE_TEXT = "content"
    }
}
