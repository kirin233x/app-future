package com.carai.app.domain.assistant.answer

import com.carai.app.core.json.asString
import com.carai.app.domain.assistant.DataField
import com.carai.app.domain.assistant.FieldType
import com.carai.app.domain.genui.binding.Binder
import com.carai.app.domain.assistant.fact.FactDefinitions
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
 * 对不上的数字换成 `--`，说法换成「没有核实」。讲道理、给建议、假设的句子不改；没查过数据时一样检查，只是没有数据能证明。
 * 高风险的回答（[strict]）只留模型引用的字段，见 [statements]。其余在数据里找不到的数字只提示用户核对。
 */
class NumberCheck(private val question: String, internal val view: FactView, internal val strict: Boolean = false, internal val queried: Set<String> = emptySet()) {
    /** @param source 改好的原文，引用还没有填。[wrong] 有内容被换掉；[unchecked] 要提示用户核对；[about] 说到了哪些功能的数据 */
    class Result(val source: String, val wrong: Boolean, val unchecked: Boolean, val about: Set<String> = emptySet())

    /** 前后文一样的句子只核对一次，流式显示时每一段都会从头问 */
    private data class Seen(val sentence: String, val before: String, val item: String?, val touched: Set<String>, val columns: List<String>)

    private class Fact(val path: String, val field: DataField?, val unit: String, val numbers: List<String>)

    internal val data get() = view.data
    internal val definitions get() = view.definitions
    private val names get() = definitions.names
    private val label get() = definitions.label

    /** 到目前为止的回答用到的数据，见 [FactView.usedAs] */
    val used: Set<String> get() = usedPaths
    private var usedPaths = HashSet<String>()
    /** 引用了、但现在没有的 */
    val missing: Set<String> get() = missingRefs
    private val missingRefs = HashSet<String>()

    private val asked = numbersIn(question).toSet()
    private val facts = mutableListOf<Fact>()
    private val known = HashSet(asked)
    private val hasData = data.keys.isNotEmpty()
    /** 用户问的就是这几种状态，如「车门锁了吗」 */
    private val mentioned = definitions.claims.filter { (_, claim) -> claim.askedIn(question) }.map { it.second }.toSet()
    private val seen = HashMap<Seen, Result>()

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
    fun check(markdown: String, context: String = "", item: String? = null, about: Set<String> = emptySet()): Result {
        if (strict) return statements(markdown)
        val whole = context.isEmpty() && item == null
        // 边生成边显示时，前面整行整行的上次已经核对过，接着往后就行
        var p = progress?.takeIf { whole && it.about == about && markdown.startsWith(it.done) } ?: Progress("", about, "", false, false, context, about, emptyList(), "")
        val out = StringBuilder(p.out)
        for (sentence in split(markdown.substring(p.done.length))) {
            val columns = if (RULER.matches(sentence.trim())) p.above.trim().trim('|').split('|').map { it.filterNot { c -> c in "*_` " } } else if (sentence.trimStart().startsWith("|")) p.columns else emptyList()
            val r = seen.getOrPut(Seen(sentence, p.before, item, p.touched, columns)) { sentence(sentence, p.before, item, p.touched, columns) }
            out.append(r.source)
            // 「电量：」单独成行时，说的是下一行
            val bare = sentence.filterNot { it.isWhitespace() || it in "#*_-|:：" }
            p = p.copy(
                wrong = p.wrong || r.wrong, unchecked = p.unchecked || r.unchecked, before = if (bare in names) bare else if (bare.isEmpty()) p.before else context,
                touched = if (p.touched.containsAll(r.about)) p.touched else p.touched + r.about, columns = columns, above = sentence,
            )
        }
        val lines = markdown.lastIndexOf('\n') + 1
        if (whole && lines == markdown.length) progress = p.copy(done = markdown, out = out.toString())
        return Result(out.toString(), p.wrong, p.wrong || p.unchecked, p.touched)
    }

    /** 核对到 [done] 为止的结果，都是写完的整行 */
    private data class Progress(
        val done: String, val about: Set<String>, val out: String, val wrong: Boolean, val unchecked: Boolean,
        val before: String, val touched: Set<String>, val columns: List<String>, val above: String,
    )
    private var progress: Progress? = null

    /** 还没写完的正文里现在能显示的部分：最后一句可能要改的先不显示 */
    fun ready(markdown: String): String {
        if (strict) return markdown.substring(0, markdown.indexOfLast { it in SENTENCE_END } + 1)
        val last = split(markdown.substring(markdown.lastIndexOf('\n') + 1)).lastOrNull()?.takeUnless { l -> l.last() in END && l.last() != ',' && !l.trimStart().startsWith("|") } ?: return markdown
        val risky = mentioned.isNotEmpty() || last.replace(LIST_MARK, "").any { it.isDigit() || it == '{' } || last.trimStart().startsWith("|") ||
            definitions.triggers.any { it in last } || (1..minOf(MAX_NAME, last.length)).any { last.takeLast(it) in definitions.prefixes }
        return if (risky) markdown.dropLast(last.length) else markdown
    }

    private fun sentence(raw: String, context: String, item: String?, touched: Set<String>, columns: List<String>): Result {
        val mark = LIST_MARK.find(raw)?.value.orEmpty()
        val text = raw.substring(mark.length)
        val aboutNow = NOW.containsMatchIn(text)
        val supposed = SUPPOSED.containsMatchIn(text)
        val about = HashSet<String>()
        // 「| Model 3 | 606 km |」说的是别的车
        val others = columns.isNotEmpty() && text.trim().trim('|').substringBefore('|').trim(' ', '*', '_').let { it.isNotEmpty() && !it[0].isDigit() && !OWN.containsMatchIn(it) && it !in names && definitions.subjects.none { s -> s in it } }
        var wrong = false
        var unchecked = false
        var from = 0
        val out = StringBuilder()
        for (m in definitions.token.findAll(text)) {
            out.append(text, from, m.range.first)
            val start = m.range.first
            var named = namesBefore(text, m.range.first, from, context).ifEmpty { listOfNotNull(AFTER.find(text.substring(m.range.last + 1))?.let { label.find(it.groupValues[1])?.takeIf { l -> l.range.first == 0 }?.value }) }.ifEmpty { listOfNotNull(measuredAfter(m, text)) }
            val rest = text.substring(m.range.last + 1)
            from = m.range.last + 1
            val path = m.groupValues[REF].trim().removePrefix("\$ref:")
            val free = supposed || general(text.substring(0, start), rest, m.groupValues[UNIT])
            if (path.isEmpty() && !hasData && !free) {
                if (named.isEmpty() && !others) named = listOfNotNull(columns.getOrNull(text.substring(0, start).trimStart().removePrefix("|").count { it == '|' })?.let(label::find)?.value)
                // 没查过数据时，单位都对不上的（「续航下降 20%」）说的是别的
                val units = if (m.groupValues[MONEY].isNotEmpty()) setOf(YUAN) else kinds(m.groupValues[UNIT])
                if (!aboutNow || !definitions.measures("", units)) named = if (others) emptyList() else named.filter { definitions.measures(it, units) }
            }
            // 没查过数据，也没在说登记过的数或现在的情况：普通的数字
            val shown = if (path.isNotEmpty()) reference(m, path, item, named) else if (free || (!hasData && !aboutNow && named.isEmpty())) m.value else literal(m, text, named, aboutNow, about)
            if (path.isNotEmpty()) about += FactDefinitions.functionOf(path.substringBefore('.'))
            if (path.isEmpty() && hasData && number(m) !in known) unchecked = true
            if (shown == null) wrong = true
            out.append(shown ?: (Binder.MISSING + m.groupValues[MARKUP]))
        }
        val filled = out.append(text, from, text.length).toString()
        val counted = if (supposed) filled else definitions.spoken.replace(filled) { m -> if (general(filled.substring(0, m.range.last + 1), "", "")) m.value else m.groupValues[1] + "（没有核实）" }
        val told = if (supposed) filled else states(counted, context, queried + touched + about, about)
        return Result(mark + told, wrong || told != filled, unchecked, about)
    }

    /** 讲道理、给建议、举例子的数字：「建议充到 90%」「低于 20% 时」。中间说到「你的、现在」就不算 */
    private fun general(before: String, after: String, unit: String): Boolean {
        val last = GENERAL.findAll(before).lastOrNull()
        return (last != null && !NOW.containsMatchIn(before.substring(last.range.last + 1))) ||
            (!NOW.containsMatchIn(before) && (LIMIT_AFTER.containsMatchIn(after) || (unit.isNotEmpty() && NORMAL_AFTER.containsMatchIn(after))))
    }

    /** 「300 公里续航」：单位也要对得上，「100 公里电耗」不算 */
    private fun measuredAfter(m: MatchResult, text: String): String? =
        label.find(text, m.range.last + 1)?.takeIf { it.range.first == m.range.last + 1 && definitions.measures(it.value, kinds(m.groupValues[UNIT])) }?.value

    /** 离得最近的名称；「电量和续航分别是 a 和 b」这样的，两个都算 */
    private fun namesBefore(text: String, at: Int, from: Int, context: String): List<String> {
        fun find(s: String) = label.findAll(s).map { it.value }.toList()
        return find(text.substring(from, at)).ifEmpty { find(text.substring(0, at)) }.ifEmpty { find(context) }
    }

    /** 客户端自己写的引用：带上单位和时间 */
    internal fun reference(path: String): String = reference(definitions.token.find("{{$path}}")!!, path, null, emptyList()) ?: Binder.MISSING

    /** 高风险的回答里，说别的业务的句子按平常的规则核对 */
    internal fun loose(): NumberCheck = if (strict) plain else this
    private val plain by lazy { NumberCheck(question, view, queried = queried).also { it.usedPaths = usedPaths } }

    /** null 表示名称和字段对不上 */
    private fun reference(m: MatchResult, path: String, item: String?, named: List<String>): String? {
        val full = if (item != null && path.startsWith("$ITEM.")) "$item[0]${path.removePrefix(ITEM)}" else path
        val field = fieldOf(full)
        if (full.substringAfter('.', "").startsWith(FactView.PAST)) return null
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
    private fun literal(m: MatchResult, text: String, named: List<String>, aboutNow: Boolean, about: MutableSet<String>): String? {
        val n = number(m)
        val units = if (m.groupValues[MONEY].isNotEmpty()) setOf(YUAN) else kinds(m.groupValues[UNIT])
        // 「3 天」这种业务自己登记的单位，前面写了它的名称才算
        val counted = units.any { it in COUNTS || (it !in FactDefinitions.UNITS && named.none { n -> definitions.measures(n, units) }) }
        fun Fact.says() = n in numbers && (units.isEmpty() || unit.isEmpty() || unit in units)
        if (named.isNotEmpty() && !counted && (units.isNotEmpty() || !OTHER_UNIT.containsMatchIn(text.substring(m.range.last + 1))))
            return m.value.takeIf { used(about, facts.firstOrNull { it.says() && (it.field == null || named.any(it.field::isCalled)) }) }
        // 没写名称：金额、说现在的情况，或数是查到的但单位不是它的
        if (YUAN in units || (units.isNotEmpty() && !counted && (aboutNow || n in known))) return m.value.takeIf { n in asked || used(about, facts.firstOrNull { it.says() }) }
        return m.value
    }

    private fun used(about: MutableSet<String>, fact: Fact?): Boolean {
        usedPaths += (fact ?: return false).path
        about += FactDefinitions.functionOf(fact.path.substringBefore('.'))
        return true
    }

    private fun states(text: String, context: String, touched: Set<String>, about: MutableSet<String>): String {
        var out = context + text
        for ((name, claim) in definitions.claims) {
            var from = 0
            // 只认最新的那一份：旧的没过期也不能证明现在是这样
            val proof = view.current(name, claim.path).firstOrNull()
            while (true) {
                val found = claim.find(out, from, name in touched || name in about, claim in mentioned, proof != null) ?: break
                about += name
                from = found.end
                if (proof != null && found.holds?.invoke(proof.second) == true) {
                    usedPaths += if (claim.path == null) proof.first else "${proof.first}.${claim.path.replace("[]", "[0]")}"
                    continue
                }
                val keep = out.substring(0, found.end).trimEnd('*', '_', '`', '~', ' ').length.coerceAtLeast(found.keep)
                val instead = proof?.let { claim.instead?.invoke(it.second) } ?: "（没有核实）"
                out = out.replaceRange(found.keep, keep, instead)
                from = found.keep + instead.length
            }
        }
        // 回答问题时什么都没有执行过
        return ACTED.replace(out, "（这次没有替你执行操作）").removePrefix(context)
    }

    /** 记下卡片里用到的引用；[source] 是列表的数据源 */
    fun use(text: String, source: String?) = REFERENCE.findAll(text).map { it.groupValues[1] }.forEach { p ->
        val path = if (source != null && p.startsWith("$ITEM.")) "$source[0]${p.removePrefix(ITEM)}" else p
        if (data.resolve(path) == null) missingRefs += path.substringBefore('.') else usedPaths += view.usedAs(path)
    }

    /** 数据里的位置对应哪个登记的字段 */
    private fun fieldOf(path: String): DataField? = definitions.field(path)

    /** 不是现在的，返回时间说明在哪里 */
    fun staleOf(path: String): String? = view.noteOf(path)

    fun unitOf(path: String, field: DataField? = fieldOf(path)): String = field?.unit
        ?: data.resolve(path.substringBefore('.') + ".unit").asString()?.takeIf { path.startsWith("${Calculator.NAME}_") && path.substringAfter('.') in Calculator.VALUES }.orEmpty()

    companion object {
        /** 引用了哪些功能 */
        internal fun functions(source: String): Set<String> = REFERENCE.findAll(source).map { FactDefinitions.functionOf(it.groupValues[1].substringBefore('.')) }.toSet()

        private const val ITEM = "item"
        private const val YUAN = "元"
        private const val END = "，。；！？;!?、"
        private const val MAX_NAME = 8
        private const val REF = 1
        private const val MONEY = 2
        private const val NUMBER = 3
        private const val MARKUP = 4
        private const val UNIT = 5
        private val UNITS = mapOf("％" to setOf("%"), "公里" to setOf("km"), "千米" to setOf("km"), "kWh" to setOf("度"), "千瓦时" to setOf("度"), "度" to setOf("度", "℃"), "°C" to setOf("℃"), "摄氏度" to setOf("℃"), "千帕" to setOf("kPa"), "块" to setOf(YUAN))
        /** 计数和时长：一句话里常常说的是别的事，不按前面的名称检查 */
        private val COUNTS = setOf("分钟", "小时", "次", "个", "分")
        private val TIGHT = setOf("%", "℃")
        private val NUMBERS = Regex("\\d+(?:\\.\\d+)?")
        private val LIST_MARK = Regex("^\\s*\\d+[.)]\\s")
        private val OTHER_UNIT = Regex("^\\s*[天月日点号年周位条万个台种步:：/-]")
        private val AFTER = Regex("^\\s*的(.{1,8})")
        private val NOW = Regex("你的|您的|我的|现在|当前|目前|此刻|刚才|刚刚|剩|还有|已经|已")
        private val SUPPOSED = Regex("如果|要是|假如|假设|万一|[？?]\\s*$")
        private val GENERAL = Regex("一般|通常|往往|标准|理想|比如|例如|建议|推荐|最好|低于|高于|不足|超过|充到|每|(?<!不)可能|会")
        private val LIMIT_AFTER = Regex("^\\s*(?:以上|以下|以内|左右)?[^，。]{0,2}(?:时|就|才|会|比较|再)")
        private val NORMAL_AFTER = Regex("^[^，。]{0,4}(?:合适|舒服|理想|是(?:正常|标准|推荐))")
        private val ACTED = Regex("(?:已经?|刚刚?|刚才)(?:帮|为|替|给)[你您](?!查|找|看|整理|总结|列|算|对比|分析|准备|说明|标|搜)[^，。；！？\\n|]*|(?:帮|为|替|给)[你您](?!查|找|看|整理|总结|列|算|对比|分析|准备|说明|标|搜)[^，。；！？\\n|]{0,12}?(?:好了|成功了?|完成了?|开了|关了|锁了|上了)")
        /** 表格里说的是用户自己、现在 */
        private val OWN = Regex("你|您|我|当前|现在|今|目前|剩")
        private val RULER = Regex("\\|?[\\s:|-]*-[\\s:|-]*")
        private const val SENTENCE_END = "。！？!?\n"

        private fun kinds(unit: String): Set<String> = if (unit.isEmpty()) emptySet() else UNITS[unit] ?: setOf(unit)
        private fun number(m: MatchResult): String = Binder.formatNumber(m.groupValues[NUMBER].replace(",", "").toDoubleOrNull() ?: 0.0)
        private fun numbersIn(text: String): List<String> = NUMBERS.findAll(text).map { Binder.formatNumber(it.value.toDouble()) }.toList()

        /** 分成一句一句，标点留在句尾。表格的一行算一句，名称和数字常常不在一格 */
        private fun split(text: String): List<String> {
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
