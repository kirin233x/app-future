package com.carai.app.domain.assistant.fact

import com.carai.app.domain.assistant.AssistantFunction
import com.carai.app.domain.assistant.Claim
import com.carai.app.domain.assistant.DataField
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

    val label: Regex by lazy { Regex(names.sortedByDescending { it.length }.joinToString("|", transform = Regex::escape).ifEmpty { "(?!)" }) }
    /** 正文里出现这些，这一句就可能要改，写完才能显示 */
    val triggers: Set<String> = names + claims.flatMap { it.second.subjects }
    /** [triggers] 的每个开头：「电」后面可能是「电量」 */
    val prefixes: Set<String> = triggers.flatMap { t -> (1..t.length).map(t::take) }.toSet()

    fun output(function: String): QueryOutput? = outputs[function]

    /** `vehicle_status_1.tires[0].kpa` → 登记的 `tires[].kpa` */
    fun field(path: String): DataField? = fields[functionOf(path.substringBefore('.'))]?.get(path.substringAfter('.', "").replace(INDEX, "[]"))

    companion object {
        private val INDEX = Regex("\\[\\d+\\]")

        /** `trip_summary_2` → `trip_summary` */
        fun functionOf(ref: String): String = ref.substringBeforeLast('_')
    }
}
