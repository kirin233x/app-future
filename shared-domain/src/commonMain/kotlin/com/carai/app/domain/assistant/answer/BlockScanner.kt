package com.carai.app.domain.assistant.answer

/**
 * 从还没写完的 `{"version":1,"blocks":[…]}` 里找出已经完整的块，边生成边显示用。
 * 只数括号和引号，不解析内容；每个字只看一次。
 */
internal class BlockScanner {
    /** 完整的块的 JSON 原文，按出现的顺序 */
    val done = ArrayList<String>()
    /** 正在写的那一块，到目前为止的原文 */
    var open: String? = null
        private set
    /** `blocks` 前面的部分，版本号在这里 */
    var head = ""
        private set

    private var at = 0
    private var depth = 0
    private var inString = false
    private var escaped = false
    /** `blocks` 数组开始的层数，0 表示还没到 */
    private var arrayDepth = 0
    private var start = -1

    /** [json] 是到目前为止的全文，只会变长 */
    fun update(json: String) {
        while (at < json.length) {
            val c = json[at++]
            when {
                escaped -> escaped = false
                inString -> if (c == '\\') escaped = true else if (c == '"') inString = false
                c == '"' -> inString = true
                c == '{' || c == '[' -> {
                    depth++
                    if (arrayDepth == 0 && c == '[' && depth == 2 && KEY.containsMatchIn(json.substring(0, at - 1))) { arrayDepth = depth; head = json.substring(0, at) }
                    else if (arrayDepth > 0 && depth == arrayDepth + 1 && start < 0) start = at - 1
                }
                c == '}' || c == ']' -> {
                    if (arrayDepth > 0 && depth == arrayDepth + 1 && start >= 0) { done += json.substring(start, at); start = -1 }
                    // 数组结束，后面的不再是块
                    if (depth == arrayDepth) arrayDepth = Int.MAX_VALUE
                    depth--
                }
            }
        }
        open = if (start >= 0) json.substring(start) else null
    }

    private companion object { val KEY = Regex("\"blocks\"\\s*:\\s*$") }
}
