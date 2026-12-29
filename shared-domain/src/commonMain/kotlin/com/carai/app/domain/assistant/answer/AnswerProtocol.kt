package com.carai.app.domain.assistant.answer

import com.carai.app.core.json.asInt
import com.carai.app.core.json.asString
import com.carai.app.core.markdown.Markdown
import com.carai.app.domain.genui.GenUiLog
import com.carai.app.domain.genui.binding.Binder
import com.carai.app.domain.genui.binding.DataContext
import com.carai.app.domain.genui.dsl.DslParser
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject

/**
 * 大模型回答的格式。模型调用 [TOOL] 工具交出一组块；没有调用工具时，`content` 整段就是 Markdown 正文。
 * 边界由工具调用决定，**不看内容像不像 JSON**：以 `{` 或反引号开头的正文照常显示。
 * ```
 * {"version": 1, "blocks": [
 *   {"id": "a", "type": "markdown", "text": "这周开了 {{trip_summary_1.distance_km}} 公里"},
 *   {"id": "b", "type": "card", "node": {"type": "Chart", "props": {…}}},
 *   {"id": "c", "type": "fact", "ref": "vehicle_status_2.doors", "presentation": "sentence"},
 *   {"id": "d", "type": "inference", "text": "可能是信号不好", "basis": ["command_diagnose_3.result"]}]}
 * ```
 * 事实和推测见 [factBlock]、[inference]，显示时还是正文块或卡片块。
 * 一块写坏了只影响它自己；版本不认识、超出数量时说明原因，不显示原文。
 * 新增块的类型不用加版本，旧 App 会当作不认识的块；改了已有写法的意思才加。
 * @param facts 检查写的内容和查到的是不是一致；预览、测试格式时不传
 */
class AnswerProtocol(private val parser: DslParser, private val data: DataContext, private val facts: NumberCheck? = null) {
    private val scanner = BlockScanner()
    private val blocks = ArrayList<MessageBlock>()
    private val ids = HashSet<String>()
    private var chars = 0
    /** 前面几块说过哪些功能的数据 */
    private var about = emptySet<String>()

    /** [arguments] 是工具参数到目前为止的全文。返回现在能显示的块，最后一块可能还没写完 */
    fun update(arguments: String): AnswerDraft {
        read(arguments)
        val open = scanner.open?.takeIf { supported() && blocks.size < MAX_BLOCKS } ?: return AnswerDraft(blocks.toList(), blocks.size)
        return AnswerDraft(blocks + (partialText(open)?.let { MessageBlock.Text(nextId(open), it) } ?: MessageBlock.Pending("open")), blocks.size)
    }

    /** 全部到齐。没写完的块丢掉，已经完整的保留 */
    fun finish(arguments: String): List<MessageBlock> {
        read(arguments)
        if (!supported()) return listOf(MessageBlock.Broken("version", "这条回答要更新 App 才能显示", retry = false))
        val lost = if (scanner.done.size > MAX_BLOCKS) MessageBlock.Broken("rest", "内容太长，只显示了前面的部分", retry = false) else if (scanner.open != null) MessageBlock.Broken("rest", "这一部分没有生成完") else null
        return blocks + listOfNotNull(lost)
    }

    private fun read(arguments: String) {
        scanner.update(arguments)
        if (!supported()) return
        while (blocks.size < minOf(scanner.done.size, MAX_BLOCKS)) blocks += block(scanner.done[blocks.size])
    }

    /** 没写版本当作 1 */
    private fun supported(): Boolean = (VERSION_KEY.find(scanner.head)?.groupValues?.get(1)?.toIntOrNull() ?: VERSION) == VERSION

    private fun block(raw: String): MessageBlock {
        val json = runCatching { lenient.parseToJsonElement(raw) as? JsonObject }.getOrNull()
        val id = unique(json?.get("id").asString())
        if (json == null) return broken(id, "格式错误")
        return when (val type = json["type"].asString()) {
            "markdown" -> {
                val text = json["text"].asString()?.trim().orEmpty()
                chars += text.length
                if (text.isEmpty()) broken(id, "没有内容") else if (chars > MAX_CHARS) broken(id, "内容太长") else text(id, text)
            }
            "card" -> json["node"]?.let { card(id, facts?.expand(it) ?: it) } ?: broken(id, "卡片不完整")
            "fact" -> facts?.factBlock(json)?.let { (text, node) -> node?.let { card(id, it) } ?: text?.let { plain(id, it) } } ?: broken(id, "没有这个数据")
            "inference" -> facts?.inference(json)?.let { plain(id, it) } ?: broken(id, "推测没有依据")
            else -> broken(id, "不认识的类型 $type")
        }
    }

    private fun card(id: String, node: JsonElement): MessageBlock.Card? =
        parser.parse(node).root?.let { n -> if (facts == null) n else facts.card(n, about)?.also { about = about + functions(it) } }?.let { MessageBlock.Card(id, it, data) }

    /** 客户端写好的，只要填引用 */
    private fun plain(id: String, source: String) = MessageBlock.Text(id, Binder.markdown(source, data)).also { about = about + NumberCheck.functions(source) }

    private fun broken(id: String, reason: String): MessageBlock {
        GenUiLog.w("AnswerProtocol", "块 $id 不能显示：$reason")
        return MessageBlock.Broken(id, "这一部分没能显示")
    }

    /** 重复或没写 id 的重新起一个，内容照常显示 */
    private fun unique(id: String?): String {
        val base = id?.take(MAX_ID)?.takeIf { it.isNotBlank() } ?: "b${ids.size}"
        return generateSequence(1) { it + 1 }.map { if (it == 1) base else "$base~$it" }.first(ids::add)
    }

    /** 正在写的块用将来会用的 id，写完时界面不会当成换了一块 */
    private fun nextId(open: String): String {
        val base = OPEN_ID.find(open)?.groupValues?.get(1)?.take(MAX_ID)?.takeIf { it.isNotBlank() } ?: "b${ids.size}"
        return generateSequence(1) { it + 1 }.map { if (it == 1) base else "$base~$it" }.first { it !in ids }
    }

    /** 还没写完的正文块里的文字；不是正文块、还没轮到文字时返回 null */
    private fun partialText(open: String): String? {
        if (!OPEN_MARKDOWN.containsMatchIn(open)) return null
        val from = OPEN_TEXT.find(open)?.range?.last?.plus(1) ?: return null
        var raw = open.substring(from)
        // 去掉写到一半的转义
        val slash = raw.lastIndexOf('\\')
        if (slash >= 0 && raw.substring(slash).let { it.length == 1 || (it[1] == 'u' && it.length < 6) } && raw.substring(0, slash).takeLastWhile { it == '\\' }.length % 2 == 0) raw = raw.substring(0, slash)
        val end = Regex("(?<!\\\\)(?:\\\\\\\\)*\"").find(raw)?.range?.last
        val text = runCatching { Json.parseToJsonElement("\"${if (end == null) raw else raw.substring(0, end)}\"").let { (it as JsonPrimitive).content } }.getOrNull() ?: return null
        // 引用写到一半时先不显示
        val ref = text.lastIndexOf("{{").takeIf { it >= 0 && text.indexOf("}}", it) < 0 } ?: text.length
        return text.substring(0, ref).removeSuffix("{").let { facts?.ready(it) ?: it }.trim().takeIf { it.isNotEmpty() }?.let { text("", it).markdown }
    }

    /** 检查过、填好引用的正文 */
    fun text(id: String, source: String): MessageBlock.Text {
        val checked = facts?.check(source, about = about)
        if (checked != null) about = about + checked.about
        return MessageBlock.Text(id, Binder.markdown(checked?.source ?: source, data), checked?.unchecked == true)
    }

    companion object {
        const val TOOL = "answer"
        const val VERSION = 1
        const val MAX_BLOCKS = 30
        private const val MAX_CHARS = 20_000
        private const val MAX_ID = 40
        private val VERSION_KEY = Regex("\"version\"\\s*:\\s*\"?(\\d+)")
        private val OPEN_ID = Regex("^\\{\\s*\"id\"\\s*:\\s*\"([^\"\\\\]*)\"")
        private val OPEN_MARKDOWN = Regex("^[^\\[]*?\"type\"\\s*:\\s*\"markdown\"")
        private val OPEN_TEXT = Regex("\"text\"\\s*:\\s*\"")
        private val lenient = Json { isLenient = true; ignoreUnknownKeys = true }

        /** 正文里写的就是一份完整的协议（有的模型不会调用工具）：按协议显示，不把原文给用户看 */
        fun envelope(content: String): Boolean {
            val root = runCatching { Json.parseToJsonElement(content.trim()) as? JsonObject }.getOrNull() ?: return false
            return root["version"].asInt() != null && root["blocks"] is JsonArray
        }

        /** 给模型的工具说明 */
        val tool: JsonObject = buildJsonObject {
            put("type", JsonPrimitive("function"))
            put("function", Json.parseToJsonElement(SCHEMA))
        }

        private const val SCHEMA = """{"name":"$TOOL","description":"用一组块回答用户：正文和卡片可以任意组合、按顺序显示。只有一两句话时不用它，直接回复文字","parameters":{"type":"object","required":["version","blocks"],"properties":{
"version":{"type":"integer","enum":[$VERSION]},
"blocks":{"type":"array","maxItems":$MAX_BLOCKS,"items":{"type":"object","required":["id","type"],"properties":{
"id":{"type":"string","description":"这条回答里不重复"},
"type":{"type":"string","enum":["markdown","card","fact","inference"],"description":"markdown=正文；card=卡片；fact=一个查到的事实，句子由客户端写；inference=你的推测，会标明没有核实"},
"text":{"type":"string","description":"type=markdown 时的正文，查到的数据用 {{数据路径}} 引用；type=inference 时的推测"},
"ref":{"type":"string","description":"type=fact 时的数据路径，如 vehicle_status_2.doors"},
"presentation":{"type":"string","enum":["sentence","inline","metric","badge"]},
"basis":{"type":"array","items":{"type":"string"},"description":"type=inference 时依据的数据路径，必填"},
"node":{"type":"object","description":"type=card 时的组件树：{type, props, children, action}。只展示一个数据时 props 写 {fact: 路径}，名称、单位、颜色由客户端填"}}}}}}}"""
    }
}
