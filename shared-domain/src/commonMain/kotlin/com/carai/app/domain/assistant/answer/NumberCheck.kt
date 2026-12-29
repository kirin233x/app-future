package com.carai.app.domain.assistant.answer

import com.carai.app.core.json.asString
import com.carai.app.domain.assistant.DataField
import com.carai.app.domain.assistant.FieldType
import com.carai.app.domain.genui.binding.Binder
import com.carai.app.domain.assistant.fact.FactView
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * 模型写的内容，要和查到的那个字段对得上，不是「这个数出现过」就行。按一句一句检查：
 * - 引用 `{{路径}}`：前面写的名称要是这个字段，单位由代码写，不是刚上报的由代码写明时间；
 * - 自己写的数字：前面写了「电量」就必须等于查到的电量、单位也对；金额必须是查到的金额；
 * - 「车门已上锁」「解锁成功了」这类说法，见 [com.carai.app.domain.assistant.Claim]。
 *
 * 对不上的数字换成 `--`，说法换成「没有核实」。讲道理、给建议、假设的句子不改；没查过数据时只管说「你的」「现在」的句子。
 * 其余在数据里找不到的数字只提示用户核对。
 */
class NumberCheck(question: String, private val view: FactView) {
    /** @param source 改好的原文，引用还没有填。[wrong] 有内容被换掉；[unchecked] 要提示用户核对 */
    class Result(val source: String, val wrong: Boolean, val unchecked: Boolean)

    private class Fact(val path: String, val field: DataField?, val unit: String, val numbers: List<String>)

    private val data get() = view.data
    private val definitions get() = view.definitions
    private val names get() = definitions.names
    private val label get() = definitions.label

    /** 到目前为止的回答用到的数据，见 [FactView.usedAs] */
    val used: Set<String> get() = usedPaths
    private val usedPaths = HashSet<String>()
    /** 引用了、但现在没有的 */
    val missing: Set<String> get() = missingRefs
    private val missingRefs = HashSet<String>()

    private val asked = numbersIn(question).toSet()
    private val facts = mutableListOf<Fact>()
    private val known = HashSet(asked)
    private val hasData = data.keys.isNotEmpty()
    private val seen = HashMap<String, Result>()

    init {
        view.latest.forEach { (ref, result) -> collect(result, ref) }
    }

    private fun collect(e: JsonElement, path: String) {
        when (e) {
            is JsonObject -> e.forEach { (k, v) -> collect(v, "$path.$k") }
            is JsonArray -> { known += "${e.size}"; e.forEachIndexed { i, v -> collect(v, "$path[$i]") } }
            is JsonPrimitive -> {
                val numbers = numbersIn(Binder.format(e))
                known += numbers
                val field = fieldOf(path)
                // 不是现在的只能引用，引用时会带上时间
                if (view.isCurrent(path, field)) facts += Fact(path, field, unitOf(path, field), numbers)
            }
        }
    }

    /** @param context 这段文字说的是什么，如列表项的标题 */
    fun check(markdown: String, context: String = "", item: String? = null): Result {
        val out = StringBuilder()
        var wrong = false
        var unchecked = false
        var before = context
        for (sentence in split(markdown)) {
            val r = seen.getOrPut("$before\u0000$item\u0000$sentence") { sentence(sentence, before, item) }
            out.append(r.source)
            wrong = wrong || r.wrong
            unchecked = unchecked || r.unchecked
            // 「电量：」单独成行时，说的是下一行
            val bare = sentence.filterNot { it.isWhitespace() || it in "#*_-|:：" }
            before = if (bare in names) bare else if (bare.isEmpty()) before else context
        }
        return Result(out.toString(), wrong, wrong || unchecked)
    }

    /** 还没写完的正文里现在能显示的部分：最后一句可能要改的先不显示 */
    fun ready(markdown: String): String {
        val last = split(markdown).lastOrNull()?.takeUnless { l -> l.last() == '\n' || (l.last() in END && l.last() != ',' && !l.trimStart().startsWith("|")) } ?: return markdown
        val risky = last.replace(LIST_MARK, "").any { it.isDigit() || it == '{' } || last.trimStart().startsWith("|") ||
            definitions.triggers.any { it in last } || (1..minOf(MAX_NAME, last.length)).any { last.takeLast(it) in definitions.prefixes }
        return if (risky) markdown.dropLast(last.length) else markdown
    }

    private fun sentence(raw: String, context: String, item: String?): Result {
        val mark = LIST_MARK.find(raw)?.value.orEmpty()
        val text = raw.substring(mark.length)
        val conditional = CONDITION.containsMatchIn(text)
        val aboutNow = NOW.containsMatchIn(text)
        val free = conditional || (GENERAL.containsMatchIn(text) && !aboutNow) || (!hasData && !aboutNow)
        var wrong = false
        var unchecked = false
        var from = 0
        val out = StringBuilder()
        for (m in TOKEN.findAll(text)) {
            out.append(text, from, m.range.first)
            val named = namesBefore(text, m.range.first, from, context).ifEmpty { listOfNotNull(AFTER.find(text.substring(m.range.last + 1))?.let { label.find(it.groupValues[1])?.takeIf { l -> l.range.first == 0 }?.value }) }
            from = m.range.last + 1
            val path = m.groupValues[REF].trim().removePrefix("\$ref:")
            val shown = if (path.isNotEmpty()) reference(m, path, item, named) else if (free) m.value else literal(m, text, named, aboutNow)
            if (path.isEmpty() && hasData && number(m) !in known) unchecked = true
            if (shown == null) wrong = true
            out.append(shown ?: (Binder.MISSING + m.groupValues[MARKUP]))
        }
        val filled = out.append(text, from, text.length).toString()
        val told = if (free) filled else states(filled, context)
        return Result(mark + told, wrong || told != filled, unchecked)
    }

    /** 离得最近的名称；「电量和续航分别是 a 和 b」这样的，两个都算 */
    private fun namesBefore(text: String, at: Int, from: Int, context: String): List<String> {
        fun find(s: String) = label.findAll(s).map { it.value }.toList()
        return find(text.substring(from, at)).ifEmpty { find(text.substring(0, at)) }.ifEmpty { find(context) }
    }

    /** null 表示名称和字段对不上 */
    private fun reference(m: MatchResult, path: String, item: String?, named: List<String>): String? {
        val full = if (item != null && path.startsWith("$ITEM.")) "$item[0]${path.removePrefix(ITEM)}" else path
        val field = fieldOf(full)
        if (data.resolve(full) == null) { missingRefs += full.substringBefore('.'); return "{{$path}}" }
        val unit = unitOf(full, field)
        // 「开了 7 次」：「开了」说的是里程，但后面是次数时不算
        val called = if (unit in COUNTS) named.filter { it in definitions.titles } else named
        if (field?.named == true && called.isNotEmpty() && called.none(field::isCalled)) return null
        val stale = view.noteOf(full, field)?.let { "{{$it}}" }.orEmpty()
        usedPaths += view.usedAs(full)
        val written = m.groupValues[UNIT]
        if (unit.isEmpty() || (written.isEmpty() && unit in COUNTS) || unit in kinds(written)) return m.value + stale
        return "{{$path}}${m.groupValues[MARKUP]}${if (unit in TIGHT) "" else " "}$unit$stale"
    }

    /** null 表示查到的数据里不是这样 */
    private fun literal(m: MatchResult, text: String, named: List<String>, aboutNow: Boolean): String? {
        val n = number(m)
        val units = if (m.groupValues[MONEY].isNotEmpty()) setOf(YUAN) else kinds(m.groupValues[UNIT])
        val counted = units.any { it in COUNTS }
        fun Fact.says() = n in numbers && (units.isEmpty() || unit.isEmpty() || unit in units)
        if (named.isNotEmpty() && !counted && (units.isNotEmpty() || !OTHER_UNIT.containsMatchIn(text.substring(m.range.last + 1))))
            return m.value.takeIf { used(facts.firstOrNull { it.says() && (it.field == null || named.any(it.field::isCalled)) }) }
        // 没写名称：金额、说现在的情况，或数是查到的但单位不是它的
        if (YUAN in units || (units.isNotEmpty() && !counted && (aboutNow || n in known))) return m.value.takeIf { n in asked || used(facts.firstOrNull { it.says() }) }
        return m.value
    }

    private fun used(fact: Fact?): Boolean = fact != null && usedPaths.add(fact.path).let { true }

    private fun states(text: String, context: String): String {
        var out = context + text
        for ((name, claim) in definitions.claims) {
            val m = claim.find(out) ?: continue
            if (NOT_A_CLAIM.containsMatchIn(out.substring(m.range.last + 1))) continue
            val holds = claim.saidBy(m)
            // 只认最新的那一份：旧的没过期也不能证明现在是这样
            val proof = view.current(name, claim.path).firstOrNull()
            if (proof != null && holds(proof.second)) { usedPaths += if (claim.path == null) proof.first else "${proof.first}.${claim.path}"; continue }
            val subject = m.groupValues[1]
            out = out.replaceRange(m.range.first + subject.length, m.range.last + 1, "（没有核实）")
        }
        return out.removePrefix(context)
    }

    /** 记下卡片里用到的引用；[source] 是列表的数据源 */
    fun use(text: String, source: String?) = REFS.findAll(text).map { it.groupValues[1] }.forEach { p ->
        val path = if (source != null && p.startsWith("$ITEM.")) "$source[0]${p.removePrefix(ITEM)}" else p
        if (data.resolve(path) == null) missingRefs += path.substringBefore('.') else usedPaths += view.usedAs(path)
    }

    /** 数据里的位置对应哪个登记的字段 */
    private fun fieldOf(path: String): DataField? = definitions.field(path)

    /** 不是现在的，返回时间说明在哪里 */
    fun staleOf(path: String): String? = view.noteOf(path)

    fun unitOf(path: String, field: DataField? = fieldOf(path)): String = field?.unit
        ?: data.resolve(path.substringBefore('.') + ".unit").asString()?.takeIf { path.startsWith("${Calculator.NAME}_") && path.substringAfter('.') in Calculator.VALUES }.orEmpty()

    private companion object {
        const val ITEM = "item"
        const val YUAN = "元"
        const val END = "，。；！？;!?、"
        const val MAX_NAME = 8
        const val REF = 1
        const val MONEY = 2
        const val NUMBER = 3
        const val MARKUP = 4
        const val UNIT = 5
        /** 引用，或自己写的数字；后面跟着加粗标记和单位 */
        val TOKEN = Regex("(?:\\{\\{([^{}]*)\\}\\}|(?:([¥￥])\\s?)?(\\d{1,3}(?:,\\d{3})+(?:\\.\\d+)?|\\d+(?:\\.\\d+)?))([*_`]*)(?:\\s*(%|％|km(?![/a-zA-Z])|公里|千米|kWh|千瓦时|度|℃|°C|摄氏度|kPa|千帕|bar|元|块|分钟|小时|次|个|分))?")
        val UNITS = mapOf("％" to setOf("%"), "公里" to setOf("km"), "千米" to setOf("km"), "kWh" to setOf("度"), "千瓦时" to setOf("度"), "度" to setOf("度", "℃"), "°C" to setOf("℃"), "摄氏度" to setOf("℃"), "千帕" to setOf("kPa"), "块" to setOf(YUAN))
        /** 计数和时长：一句话里常常说的是别的事，不按前面的名称检查 */
        val COUNTS = setOf("分钟", "小时", "次", "个", "分")
        val TIGHT = setOf("%", "℃")
        val REFS = Regex("\\{\\{([^{}]*)\\}\\}")
        val NUMBERS = Regex("\\d+(?:\\.\\d+)?")
        val LIST_MARK = Regex("^\\s*\\d+[.)]\\s")
        val OTHER_UNIT = Regex("^\\s*[天月日点号年周位条万个台种步:：/-]")
        val AFTER = Regex("^\\s*的(.{1,8})")
        val NOW = Regex("你的|您的|现在|当前|目前|此刻|剩|还有|已经|已")
        val CONDITION = Regex("低于|高于|不足|充到|以上|以下|以内|如果|要是|假如|万一|建议|推荐|[？?]\\s*$")
        val GENERAL = Regex("一般|通常|往往|标准|范围|合适|舒服|理想|比如|例如")
        /** 「上锁后」「开着会」说的不是现在的状态 */
        val NOT_A_CLAIM = Regex("^(?:[后前时吗呢会就的]|之后|以后)")

        fun kinds(unit: String): Set<String> = if (unit.isEmpty()) emptySet() else UNITS[unit] ?: setOf(unit)
        fun number(m: MatchResult): String = Binder.formatNumber(m.groupValues[NUMBER].replace(",", "").toDoubleOrNull() ?: 0.0)
        fun numbersIn(text: String): List<String> = NUMBERS.findAll(text).map { Binder.formatNumber(it.value.toDouble()) }.toList()

        /** 分成一句一句，标点留在句尾。表格的一行算一句，名称和数字常常不在一格 */
        fun split(text: String): List<String> {
            val out = mutableListOf<String>()
            var from = 0
            var table = text.startsWith("|")
            text.forEachIndexed { i, c ->
                // 「9,000」里的不是断句；逗号在最后时还不知道后面是什么
                val thousands = c == ',' && text.getOrNull(i + 1)?.isDigit() != false
                if (c == '\n' || (c in END && !table && !thousands)) {
                    out += text.substring(from, i + 1)
                    from = i + 1
                    if (c == '\n') table = text.startsWith("|", from)
                }
            }
            if (from < text.length) out += text.substring(from)
            return out
        }
    }
}
