package com.carai.app.core.util

import kotlin.random.Random

object Ids {
    private const val HEX = "0123456789abcdef"

    /** 随机 UUID v4（小写、带连字符）。用于请求 traceId、本地临时 ID 等，不用于安全场景。 */
    fun uuid(random: Random = Random.Default): String {
        val bytes = random.nextBytes(16)
        bytes[6] = ((bytes[6].toInt() and 0x0F) or 0x40).toByte()
        bytes[8] = ((bytes[8].toInt() and 0x3F) or 0x80).toByte()
        val sb = StringBuilder(36)
        bytes.forEachIndexed { i, b ->
            if (i == 4 || i == 6 || i == 8 || i == 10) sb.append('-')
            val v = b.toInt() and 0xFF
            sb.append(HEX[v shr 4]).append(HEX[v and 0x0F])
        }
        return sb.toString()
    }

    /** 短 ID（默认 12 位字母数字） */
    fun short(length: Int = 12, random: Random = Random.Default): String {
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789"
        return buildString(length) { repeat(length) { append(chars[random.nextInt(chars.length)]) } }
    }
}
