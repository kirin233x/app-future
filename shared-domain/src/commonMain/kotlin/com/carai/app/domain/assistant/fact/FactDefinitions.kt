package com.carai.app.domain.assistant.fact

import com.carai.app.domain.assistant.AssistantFunction
import com.carai.app.domain.assistant.Claim
import com.carai.app.domain.assistant.DataField
import com.carai.app.domain.assistant.FieldType
import com.carai.app.domain.assistant.QueryOutput

/** 各业务登记的事实，按名字查。只在登记完以后建一次，不认识具体业务 */
class FactDefinitions(functions: List<AssistantFunction>) {
    private val outputs: Map<String, QueryOutput> = functions.mapNotNull { f -> f.output?.let { f.name to it } }.toMap()
    private val fields: Map<String, Map<String, DataField>> = outputs.mapValues { (_, o) -> o.fields.associateBy { it.path } }
    private val named = outputs.values.flatMap { it.fields.toList() }.filter { it.named }

    val titles: Set<String> = named.map { it.title }.toSet()
    /** 回答里会用来称呼字段的名字 */
    val names: Set<String> = named.flatMap { it.names }.toSet()
    /** 哪个功能的哪种说法 */
    val claims: List<Pair<String, Claim>> = outputs.flatMap { (name, o) -> o.claims.map { name to it } }

    /** 引用，或自己写的数字；后面跟着加粗标记和单位。业务登记的新单位自动加上 */
    val token: Regex = Regex("(?:\\{\\{([^{}]*)\\}\\}|(?:([¥￥])\\s?)?(\\d{1,3}(?:,\\d{3})+(?:\\.\\d+)?|\\d+(?:\\.\\d+)?))([*_`]*)(?:\\s*(%|％|km(?![/a-zA-Z])|公里|千米|kWh|千瓦时|度|℃|°C|摄氏度|kPa|千帕|bar|元|块|分钟|小时|次|个|分" + named.map { it.unit }.filter { it.isNotEmpty() && it !in UNITS }.distinct().joinToString("") { "|" + Regex.escape(it) } + "))?")

    /** 登记过的说法说的是什么：车况、保单 */
    val subjects: Set<String> = claims.flatMap { it.second.subjects }.toSet()

    val label: Regex by lazy { Regex(names.sortedByDescending { it.length }.joinToString("|", transform = Regex::escape).ifEmpty { "(?!)" }) }
    /** 正文里出现这些，这一句就可能要改，写完才能显示 */
    val triggers: Set<String> = names + subjects + claims.flatMap { it.second.words } + ACTED
    /** [triggers] 的每个开头：「电」后面可能是「电量」 */
    val prefixes: Set<String> = triggers.flatMap { t -> (1..t.length).map(t::take) }.toSet()

    /** 高风险的功能 */
    val strict: Set<String> = outputs.filterValues { it.strict }.keys
    /** 只有称呼数字的名字 */
    private val numbers = named.filter { it.type == FieldType.NUMBER }

    /** 「电量百分之八十五」「续航三百公里」：中文数字没法和数据比，写了就要核对不了 */
    val spoken: Regex by lazy {
        val name = numbers.flatMap { it.names }.distinct().sortedByDescending { it.length }.joinToString("|", transform = Regex::escape).ifEmpty { "(?!)" }
        Regex("($name)([^，。；0-9]{0,6}?)(?:百分之[零一二三四五六七八九十百]+|[零一二两三四五六七八九十百千]{2,}|一半|[一二三四五六七八九]成)[^，。；！？\\n|]*")
    }

    /** 有没有叫 [name]、单位是 [units] 之一的数字 */
    fun measures(name: String, units: Set<String>): Boolean = numbers.any { it.isCalled(name) && (units.isEmpty() || it.unit in units) }

    /** 登记过的功能叫什么 */
    fun titleOf(function: String): String? = titleOf[function]
    private val titleOf = functions.associate { it.name to it.title }

    fun output(function: String): QueryOutput? = outputs[function]

    /** `vehicle_status_1.tires[0].kpa` → 登记的 `tires[].kpa` */
    fun field(path: String): DataField? = fields[functionOf(path.substringBefore('.'))]?.get(path.substringAfter('.', "").replace(INDEX, "[]"))

    companion object {
        /** 「已经帮你……」 */
        private val ACTED = listOf("帮你", "帮您", "为你", "为您", "替你", "替您", "给你", "给您")
        /** 大家都用的单位，和 [token] 里写的一致 */
        val UNITS = setOf("%", "km", "度", "℃", "kPa", "bar", "元", "分钟", "小时", "次", "个", "分")
        private val INDEX = Regex("\\[\\d+\\]")

        /** `trip_summary_2` → `trip_summary` */
        fun functionOf(ref: String): String = ref.substringBeforeLast('_')
    }
}
