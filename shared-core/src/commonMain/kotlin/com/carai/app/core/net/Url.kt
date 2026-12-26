package com.carai.app.core.net

/** URL 拼接与编码（common 代码没有 java.net.URLEncoder） */
object Url {
    private const val UNRESERVED = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_.~"
    private const val HEX = "0123456789ABCDEF"

    /** RFC 3986 百分号编码（UTF-8），空格编码为 %20 */
    fun encode(value: String): String {
        val sb = StringBuilder()
        for (b in value.encodeToByteArray()) {
            val c = (b.toInt() and 0xFF)
            if (c < 0x80 && UNRESERVED.indexOf(c.toChar()) >= 0) {
                sb.append(c.toChar())
            } else {
                sb.append('%').append(HEX[c shr 4]).append(HEX[c and 0x0F])
            }
        }
        return sb.toString()
    }

    fun decode(value: String): String {
        val bytes = ArrayList<Byte>(value.length)
        var i = 0
        while (i < value.length) {
            val ch = value[i]
            when {
                ch == '%' && i + 2 < value.length && value.substring(i + 1, i + 3).toIntOrNull(16) != null -> {
                    bytes += value.substring(i + 1, i + 3).toInt(16).toByte()
                    i += 3
                }
                ch == '+' -> { bytes += ' '.code.toByte(); i++ }
                else -> {
                    ch.toString().encodeToByteArray().forEach { bytes += it }
                    i++
                }
            }
        }
        return bytes.toByteArray().decodeToString()
    }

    /** 小写域名，不含端口；取不到返回空。`https://a.com@b.com/` 的域名是 b.com */
    fun host(url: String): String {
        if ("://" !in url) return ""
        val authority = url.substringAfter("://").takeWhile { it != '/' && it != '?' && it != '#' && it != '\\' }.substringAfterLast('@')
        return (if (authority.startsWith("[")) authority.substringBefore(']') + "]" else authority.substringBefore(':')).lowercase()
    }

    /** 以 / 开头的路径，不含查询参数 */
    fun path(url: String): String =
        "/" + url.substringAfter("://").substringBefore('?').substringBefore('#').substringAfter('/', "")

    /** 查询参数：null 值跳过，集合值展开为同名多参数 */
    fun query(params: Map<String, Any?>): String =
        params.flatMap { (k, v) ->
            when (v) {
                null -> emptyList()
                is Iterable<*> -> v.filterNotNull().map { encode(k) + "=" + encode(it.toString()) }
                else -> listOf(encode(k) + "=" + encode(v.toString()))
            }
        }.joinToString("&")

    /**
     * 拼接 baseUrl + path + query。path 为完整 URL（http/https 开头）时忽略 baseUrl。
     * build("https://a.com/api/", "/v1/user", mapOf("id" to 1)) == "https://a.com/api/v1/user?id=1"
     */
    fun build(baseUrl: String, path: String, params: Map<String, Any?> = emptyMap()): String {
        val base = if (path.startsWith("http://") || path.startsWith("https://")) {
            path
        } else if (path.isEmpty()) {
            baseUrl
        } else {
            baseUrl.trimEnd('/') + "/" + path.trimStart('/')
        }
        val q = query(params)
        if (q.isEmpty()) return base
        return base + (if (base.contains('?')) "&" else "?") + q
    }
}
