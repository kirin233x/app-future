package com.carai.app.domain.assistant.understand

import com.carai.app.core.util.Codec

/** 行 = 输出通道。[data] 按行存放 */
class Matrix(val rows: Int, private val cols: Int, private val data: FloatArray, val bias: FloatArray) {
    fun apply(x: FloatArray): FloatArray = bias.copyOf().also { addTo(it, x) }

    fun addTo(out: FloatArray, x: FloatArray) {
        var p = 0
        for (r in 0 until rows) {
            var sum = 0f
            for (c in 0 until cols) sum += data[p++] * x[c]
            out[r] += sum
        }
    }
}

/** 8 位字向量表，按行取用时再还原成浮点 */
class Embedding(private val dim: Int, private val scales: FloatArray, private val raw: ByteArray, private val offset: Int) {
    fun row(i: Int): FloatArray = FloatArray(dim) { raw[offset + i * dim + it] * scales[i] }
}

/**
 * 模型文件，由 `intent-model/intent_model/export.py` 生成。二进制内容依次是：
 * 字向量、线性层、三层卷积（每层三个 hidden×hidden，对应前 / 中 / 后）、意图层、槽位层。
 * 每块 = 每行一个 float32 缩放系数（小端）+ int8 权重；除字向量外后面再跟 float32 偏置。
 */
class IntentWeights(
    val chars: String, val intents: List<String>, val slots: List<String>,
    /** 每个意图用得到的槽位，与 [intents] 一一对应 */
    val intentSlots: List<Set<String>>,
    dim: Int, hidden: Int, blob: ByteArray,
) {
    val embedding: Embedding
    val proj: Matrix
    val convs: List<List<Matrix>>
    val intent: Matrix
    val slot: Matrix

    init {
        val r = Reader(blob)
        val rows = chars.length + 2
        val scales = r.floats(rows)
        embedding = Embedding(dim, scales, blob, r.skip(rows * dim))
        proj = r.matrix(hidden, dim)
        convs = List(CONV_LAYERS) {
            val kernels = List(3) { r.kernel(hidden, hidden) }
            val bias = r.floats(hidden)
            kernels.map { Matrix(hidden, hidden, it, bias) }
        }
        intent = r.matrix(intents.size, hidden * 2)
        slot = r.matrix(slots.size, hidden * 2)
        require(r.position == blob.size) { "模型文件长度不对：${r.position} / ${blob.size}" }
    }

    private class Reader(private val b: ByteArray) {
        var position = 0
            private set

        fun skip(n: Int): Int = position.also { position += n }

        fun floats(n: Int) = FloatArray(n) {
            val p = skip(4)
            Float.fromBits((0..3).fold(0) { acc, i -> acc or ((b[p + i].toInt() and 0xFF) shl (8 * i)) })
        }

        fun kernel(rows: Int, cols: Int): FloatArray {
            val scales = floats(rows)
            val p = skip(rows * cols)
            return FloatArray(rows * cols) { b[p + it] * scales[it / cols] }
        }

        fun matrix(rows: Int, cols: Int): Matrix = kernel(rows, cols).let { Matrix(rows, cols, it, floats(rows)) }
    }

    companion object {
        private const val CONV_LAYERS = 3

        /** 随包内置的模型 */
        fun bundled(): IntentWeights = with(IntentModelData) {
            IntentWeights(chars, intents, slots, intentSlots.map { s -> s.split(',').filter { it.isNotEmpty() }.toSet() }, DIM, HIDDEN, Codec.base64Decode(blob.joinToString("")))
        }
    }
}
