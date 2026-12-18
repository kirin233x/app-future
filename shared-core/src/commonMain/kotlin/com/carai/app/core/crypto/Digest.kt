package com.carai.app.core.crypto

import com.carai.app.core.util.Codec
import kotlin.math.abs
import kotlin.math.sin

/**
 * 摘要算法（纯 Kotlin 实现，三端结果一致，可在 JVM 单测）。
 * MD5 / SHA-1 只用于校验、签名兼容老接口，不要用于存储密码。
 */
object Digest {
    fun md5(data: ByteArray): ByteArray = Md5.digest(data)
    fun sha1(data: ByteArray): ByteArray = Sha1.digest(data)
    fun sha256(data: ByteArray): ByteArray = Sha256.digest(data)

    fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray {
        val block = 64
        var k = if (key.size > block) sha256(key) else key
        k = k.copyOf(block)
        val ipad = ByteArray(block) { (k[it].toInt() xor 0x36).toByte() }
        val opad = ByteArray(block) { (k[it].toInt() xor 0x5c).toByte() }
        return sha256(opad + sha256(ipad + data))
    }

    fun md5Hex(text: String): String = Codec.hex(md5(text.encodeToByteArray()))
    fun sha1Hex(text: String): String = Codec.hex(sha1(text.encodeToByteArray()))
    fun sha256Hex(text: String): String = Codec.hex(sha256(text.encodeToByteArray()))
    fun hmacSha256Hex(key: String, text: String): String =
        Codec.hex(hmacSha256(key.encodeToByteArray(), text.encodeToByteArray()))
}

private fun Int.rotl(n: Int) = (this shl n) or (this ushr (32 - n))
private fun Int.rotr(n: Int) = (this ushr n) or (this shl (32 - n))

/** 补位：0x80 + 0… + 64 位长度（bigEndian 决定长度字节序） */
private fun pad(data: ByteArray, bigEndian: Boolean): ByteArray {
    val bitLen = data.size.toLong() * 8
    val padLen = ((56 - (data.size + 1) % 64) + 64) % 64
    val out = ByteArray(data.size + 1 + padLen + 8)
    data.copyInto(out)
    out[data.size] = 0x80.toByte()
    for (i in 0 until 8) {
        val b = (bitLen ushr (8 * i)).toByte()
        if (bigEndian) out[out.size - 1 - i] = b else out[out.size - 8 + i] = b
    }
    return out
}

private fun readIntBE(b: ByteArray, off: Int) =
    ((b[off].toInt() and 0xFF) shl 24) or ((b[off + 1].toInt() and 0xFF) shl 16) or
        ((b[off + 2].toInt() and 0xFF) shl 8) or (b[off + 3].toInt() and 0xFF)

private fun readIntLE(b: ByteArray, off: Int) =
    (b[off].toInt() and 0xFF) or ((b[off + 1].toInt() and 0xFF) shl 8) or
        ((b[off + 2].toInt() and 0xFF) shl 16) or ((b[off + 3].toInt() and 0xFF) shl 24)

private fun IntArray.toBytes(bigEndian: Boolean): ByteArray {
    val out = ByteArray(size * 4)
    forEachIndexed { i, v ->
        for (j in 0 until 4) {
            val shift = if (bigEndian) 24 - 8 * j else 8 * j
            out[i * 4 + j] = (v ushr shift).toByte()
        }
    }
    return out
}

private object Md5 {
    private val S = intArrayOf(
        7, 12, 17, 22, 7, 12, 17, 22, 7, 12, 17, 22, 7, 12, 17, 22,
        5, 9, 14, 20, 5, 9, 14, 20, 5, 9, 14, 20, 5, 9, 14, 20,
        4, 11, 16, 23, 4, 11, 16, 23, 4, 11, 16, 23, 4, 11, 16, 23,
        6, 10, 15, 21, 6, 10, 15, 21, 6, 10, 15, 21, 6, 10, 15, 21,
    )
    private val K = IntArray(64) { (abs(sin((it + 1).toDouble())) * 4294967296.0).toLong().toInt() }

    fun digest(data: ByteArray): ByteArray {
        val msg = pad(data, bigEndian = false)
        val h = intArrayOf(0x67452301, 0xefcdab89.toInt(), 0x98badcfe.toInt(), 0x10325476)
        val m = IntArray(16)
        for (chunk in msg.indices step 64) {
            for (i in 0 until 16) m[i] = readIntLE(msg, chunk + i * 4)
            var a = h[0]; var b = h[1]; var c = h[2]; var d = h[3]
            for (i in 0 until 64) {
                var f: Int
                val g: Int
                when (i / 16) {
                    0 -> { f = (b and c) or (b.inv() and d); g = i }
                    1 -> { f = (d and b) or (d.inv() and c); g = (5 * i + 1) % 16 }
                    2 -> { f = b xor c xor d; g = (3 * i + 5) % 16 }
                    else -> { f = c xor (b or d.inv()); g = (7 * i) % 16 }
                }
                f += a + K[i] + m[g]
                a = d; d = c; c = b
                b += f.rotl(S[i])
            }
            h[0] += a; h[1] += b; h[2] += c; h[3] += d
        }
        return h.toBytes(bigEndian = false)
    }
}

private object Sha1 {
    fun digest(data: ByteArray): ByteArray {
        val msg = pad(data, bigEndian = true)
        val h = intArrayOf(0x67452301, 0xEFCDAB89.toInt(), 0x98BADCFE.toInt(), 0x10325476, 0xC3D2E1F0.toInt())
        val w = IntArray(80)
        for (chunk in msg.indices step 64) {
            for (i in 0 until 16) w[i] = readIntBE(msg, chunk + i * 4)
            for (i in 16 until 80) w[i] = (w[i - 3] xor w[i - 8] xor w[i - 14] xor w[i - 16]).rotl(1)
            var a = h[0]; var b = h[1]; var c = h[2]; var d = h[3]; var e = h[4]
            for (i in 0 until 80) {
                val (f, k) = when (i / 20) {
                    0 -> ((b and c) or (b.inv() and d)) to 0x5A827999
                    1 -> (b xor c xor d) to 0x6ED9EBA1
                    2 -> ((b and c) or (b and d) or (c and d)) to 0x8F1BBCDC.toInt()
                    else -> (b xor c xor d) to 0xCA62C1D6.toInt()
                }
                val t = a.rotl(5) + f + e + k + w[i]
                e = d; d = c; c = b.rotl(30); b = a; a = t
            }
            h[0] += a; h[1] += b; h[2] += c; h[3] += d; h[4] += e
        }
        return h.toBytes(bigEndian = true)
    }
}

private object Sha256 {
    private val K = longArrayOf(
        0x428a2f98, 0x71374491, 0xb5c0fbcf, 0xe9b5dba5, 0x3956c25b, 0x59f111f1, 0x923f82a4, 0xab1c5ed5,
        0xd807aa98, 0x12835b01, 0x243185be, 0x550c7dc3, 0x72be5d74, 0x80deb1fe, 0x9bdc06a7, 0xc19bf174,
        0xe49b69c1, 0xefbe4786, 0x0fc19dc6, 0x240ca1cc, 0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
        0x983e5152, 0xa831c66d, 0xb00327c8, 0xbf597fc7, 0xc6e00bf3, 0xd5a79147, 0x06ca6351, 0x14292967,
        0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13, 0x650a7354, 0x766a0abb, 0x81c2c92e, 0x92722c85,
        0xa2bfe8a1, 0xa81a664b, 0xc24b8b70, 0xc76c51a3, 0xd192e819, 0xd6990624, 0xf40e3585, 0x106aa070,
        0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
        0x748f82ee, 0x78a5636f, 0x84c87814, 0x8cc70208, 0x90befffa, 0xa4506ceb, 0xbef9a3f7, 0xc67178f2,
    ).map { it.toInt() }.toIntArray()

    fun digest(data: ByteArray): ByteArray {
        val msg = pad(data, bigEndian = true)
        val h = longArrayOf(
            0x6a09e667, 0xbb67ae85, 0x3c6ef372, 0xa54ff53a, 0x510e527f, 0x9b05688c, 0x1f83d9ab, 0x5be0cd19,
        ).map { it.toInt() }.toIntArray()
        val w = IntArray(64)
        for (chunk in msg.indices step 64) {
            for (i in 0 until 16) w[i] = readIntBE(msg, chunk + i * 4)
            for (i in 16 until 64) {
                val s0 = w[i - 15].rotr(7) xor w[i - 15].rotr(18) xor (w[i - 15] ushr 3)
                val s1 = w[i - 2].rotr(17) xor w[i - 2].rotr(19) xor (w[i - 2] ushr 10)
                w[i] = w[i - 16] + s0 + w[i - 7] + s1
            }
            var a = h[0]; var b = h[1]; var c = h[2]; var d = h[3]
            var e = h[4]; var f = h[5]; var g = h[6]; var hh = h[7]
            for (i in 0 until 64) {
                val s1 = e.rotr(6) xor e.rotr(11) xor e.rotr(25)
                val ch = (e and f) xor (e.inv() and g)
                val t1 = hh + s1 + ch + K[i] + w[i]
                val s0 = a.rotr(2) xor a.rotr(13) xor a.rotr(22)
                val maj = (a and b) xor (a and c) xor (b and c)
                val t2 = s0 + maj
                hh = g; g = f; f = e; e = d + t1
                d = c; c = b; b = a; a = t1 + t2
            }
            h[0] += a; h[1] += b; h[2] += c; h[3] += d; h[4] += e; h[5] += f; h[6] += g; h[7] += hh
        }
        return h.toBytes(bigEndian = true)
    }
}
