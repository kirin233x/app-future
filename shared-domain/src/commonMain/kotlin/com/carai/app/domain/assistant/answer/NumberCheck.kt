package com.carai.app.domain.assistant.answer

import com.carai.app.domain.genui.binding.Binder
import com.carai.app.domain.genui.binding.DataContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * 模型应该用 `{{路径}}` 引用数字。它自己写出来的，要能在查到的数据或用户的话里找到，否则提示用户核对。
 * 只提示，不改字：普通常识（「胎压一般 2.3 到 2.5」）里也会有数字。
 */
class NumberCheck(question: String, data: DataContext) {
    private val known = buildSet {
        addAll(numbersIn(question))
        data.keys.forEach { key -> data.resolve(key)?.let { collect(it) } }
    }

    private fun MutableSet<String>.collect(e: JsonElement) {
        when (e) {
            is JsonObject -> e.values.forEach { collect(it) }
            is JsonArray -> { add("${e.size}"); e.forEach { collect(it) } }
            is JsonPrimitive -> addAll(numbersIn(Binder.format(e)))
        }
    }

    fun passes(markdown: String): Boolean = numbersIn(markdown.replace(REF, " ").replace(LIST_MARK, "")).all { it in known }

    private companion object {
        val NUMBER = Regex("\\d+(?:\\.\\d+)?")
        val REF = Regex("\\{\\{[^{}]*\\}\\}")
        val LIST_MARK = Regex("(?m)^\\s*\\d+[.)]\\s")
        fun numbersIn(text: String): List<String> = NUMBER.findAll(text).map { Binder.formatNumber(it.value.toDouble()) }.toList()
    }
}
