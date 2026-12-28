package com.carai.app.domain.genui.agent

import com.carai.app.core.json.asInt
import com.carai.app.core.json.asString
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** 模型的回复到目前为止的样子 */
interface LlmPartial {
    val text: String
    /** 正在调用 [tool] 时，已经收到的参数原文（还不是完整的 JSON）；没有调用时为 null */
    fun arguments(tool: String): String?
}

/** 把流式回复的一段段 `choices[0].delta` 拼成一条完整的消息 */
internal class LlmStream : LlmPartial {
    private class Call(var id: String = "", var name: String = "", val arguments: StringBuilder = StringBuilder())

    private val content = StringBuilder()
    private val calls = LinkedHashMap<Int, Call>()
    override val text: String get() = content.toString()
    var done = false
    var error: JsonElement? = null
        private set

    override fun arguments(tool: String): String? = calls.values.firstOrNull { it.name == tool }?.arguments?.toString()

    /** 返回内容有没有变多 */
    fun append(chunk: JsonObject): Boolean {
        chunk["error"]?.takeIf { it !is JsonNull }?.let { error = it }
        val choice = (chunk["choices"] as? JsonArray)?.firstOrNull() as? JsonObject ?: return false
        if (choice["finish_reason"].asString() != null) done = true
        val delta = choice["delta"] as? JsonObject ?: return false
        var grew = false
        (delta["tool_calls"] as? JsonArray)?.forEachIndexed { i, item ->
            val o = item as? JsonObject ?: return@forEachIndexed
            val call = calls.getOrPut(o["index"].asInt() ?: i) { Call() }
            // id 和名字只在第一段里有，参数分多段
            o["id"].asString()?.takeIf { it.isNotEmpty() }?.let { call.id = it }
            val fn = o["function"] as? JsonObject
            fn?.get("name").asString()?.takeIf { it.isNotEmpty() }?.let { call.name = it }
            fn?.get("arguments").asString()?.takeIf { it.isNotEmpty() }?.let { call.arguments.append(it); grew = true }
        }
        val more = delta["content"].asString().orEmpty()
        content.append(more)
        return grew || more.isNotEmpty()
    }

    /** 和非流式的 `choices[0].message` 同样的结构 */
    fun message(): JsonObject = buildJsonObject {
        put("content", text)
        if (calls.isNotEmpty()) put("tool_calls", buildJsonArray {
            calls.values.forEach { c ->
                addJsonObject {
                    put("id", c.id)
                    put("type", "function")
                    putJsonObject("function") {
                        put("name", c.name)
                        put("arguments", c.arguments.toString())
                    }
                }
            }
        })
    }

    companion object { const val DONE = "[DONE]" }
}
