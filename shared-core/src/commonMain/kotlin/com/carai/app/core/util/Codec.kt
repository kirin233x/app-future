package com.carai.app.core.util

import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

@OptIn(ExperimentalEncodingApi::class)
object Codec {
    fun base64Encode(bytes: ByteArray): String = Base64.encode(bytes)
    fun base64Decode(text: String): ByteArray = Base64.decode(text)
    fun base64UrlEncode(bytes: ByteArray): String = Base64.UrlSafe.encode(bytes).trimEnd('=')

    fun hex(bytes: ByteArray): String = buildString(bytes.size * 2) {
        bytes.forEach {
            val v = it.toInt() and 0xFF
            append("0123456789abcdef"[v shr 4]).append("0123456789abcdef"[v and 0x0F])
        }
    }
}
