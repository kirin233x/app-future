package com.carai.app.domain.assistant.fact

import com.carai.app.core.time.AppClock
import com.carai.app.core.time.DateTimes
import com.carai.app.domain.assistant.AssistantOwner
import com.carai.app.domain.assistant.DataField
import com.carai.app.domain.genui.binding.Binder
import com.carai.app.domain.genui.binding.DataContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * 这次会话查到的事实。一次查询一份，互不覆盖；哪一份能当作现在的，都在这里判断，只在内存里。
 *
 * 同一个功能、同样的查询范围、同一个归属（登录、车、权限）算同一个对象，里面**采样时间最新**的是当前的；没有采样时间的按发出查询的先后，
 * 不按到达先后。其余的只能当历史，显示时带着时间。下面几种情况没有「当前」值，旧的不能顶上：
 * 最近一次没查到、没有返回这个字段、之后有操作可能改变了它（`QueryOutput.doubts`）。
 */
internal class FactStore(private val clock: AppClock, private val definitions: FactDefinitions, private val owner: () -> AssistantOwner) {
    /** @param sampled 各字段是什么时候的情况。[inputs] 计算结果用到的数据路径 */
    class Record(
        val call: Int, val function: String, val scope: String, val owner: AssistantOwner, val startedAt: Long, val expiresAt: Long?,
        /** 没查到时为 null */
        val result: JsonObject?, val sampled: Map<String, Long> = emptyMap(), val inputs: Set<String> = emptySet(),
    ) {
        val ref = "${function}_$call"
    }

    private var records = listOf<Record>()
    private var calls = 0

    /** 发出查询时先占一个位置：先发的后到，也不会被当成新的 */
    fun start(): Int = ++calls

    /** @param given 可以引用的内容；[raw] 业务返回的原始数据，只用来取采样时间。返回引用时用的名字 */
    fun add(call: Int, function: String, args: Map<String, String>, given: JsonObject?, raw: JsonObject?, startedAt: Long, queriedBy: AssistantOwner): String {
        val output = definitions.output(function)
        val context = DataContext(mapOf("r" to (raw ?: JsonObject(emptyMap()))))
        val sampled = output?.fields.orEmpty().mapNotNull { f -> f.observed?.let { Binder.asNumber(context.resolve("r.$it")) }?.let { f.path to it.toLong() } }.toMap()
        val scope = (output?.scope ?: args.keys.toList()).sorted().joinToString("&") { "$it=${args[it].orEmpty()}" }
        return keep(Record(call, function, scope, queriedBy, startedAt, output?.expiresAt(startedAt), given, sampled))
    }

    /** 由 [inputs] 算出来的，跟着其中最早的一起过期 */
    fun calculated(name: String, result: JsonObject, inputs: Set<String>): String {
        val call = start()
        val refs = inputs.map { it.substringBefore('.') }.toSet()
        val expiresAt = records.filter { it.ref in refs }.mapNotNull { it.expiresAt }.minOrNull()
        return keep(Record(call, name, "$call", owner(), clock.nowMillis(), expiresAt, result, inputs = inputs))
    }

    private fun keep(r: Record): String {
        records = (records + r).sortedBy { it.call }.takeLast(KEPT)
        return r.ref
    }

    fun view(): FactView {
        val now = clock.nowMillis()
        val me = owner()
        val mine = records.filter { !it.owner.leftFor(me) }
        val doubts = mine.map { it.function }.distinct().associateWith { definitions.output(it)?.doubts?.invoke().orEmpty() }.filterValues { it.isNotEmpty() }
        return FactView(definitions, mine, mine.filter { it.result != null && (it.expiresAt == null || now < it.expiresAt) }, me, doubts, records)
    }

    /** [view] 还是不是现在的样子。边生成边显示时每一段都会问，所以只比较几个值 */
    fun isCurrent(view: FactView): Boolean =
        view.source === records && (view.expiresAt?.let { clock.nowMillis() < it } ?: true) && owner() == view.owner && view.functions.all { definitions.output(it)?.doubts?.invoke().orEmpty() == view.doubts[it].orEmpty() }

    /** 用过 [used] 的回答现在还对不对，写法见 [FactView.usedAs] */
    fun usable(used: Set<String>): Boolean = view().let { v -> used.all { it.substringBefore('.') in v.data.keys && ('.' !in it || v.isCurrent(it)) } }

    private companion object { const val KEPT = 12 }
}

/** 某一刻能用的事实 */
class FactView internal constructor(
    val definitions: FactDefinitions, private val all: List<FactStore.Record>, private val live: List<FactStore.Record>,
    internal val owner: AssistantOwner, internal val doubts: Map<String, Map<String, Long>>, internal val source: Any,
) {
    /** 有登记影响因素的功能，见 `QueryOutput.doubts` */
    internal val functions: List<String> = live.map { it.function }.distinct()
    internal val expiresAt: Long? = live.mapNotNull { it.expiresAt }.minOrNull()
    /** 引用 → 不是最新的字段（登记的写法）→ 是什么时候的 */
    private val past: Map<String, Map<String, Long>> = buildMap { live.forEach { r -> pastOf(r).takeIf { it.isNotEmpty() }?.let { put(r.ref, it) } } }

    /** 没有过期的数据。不是最新的多一个 [PAST]，里面是显示用的时间说明 */
    val data: DataContext = DataContext(live.associate { r ->
        r.ref to (past[r.ref]?.let { p -> JsonObject(r.result!! + (PAST to JsonObject(p.entries.associate { (f, at) -> key(f) to JsonPrimitive("（${DateTimes.formatMillis(at, "M月d日 HH:mm")} 的情况）") }))) } ?: r.result!!)
    })

    internal val latest: List<Pair<String, JsonObject>> get() = live.map { it.ref to it.result!! }

    /** 整份都不是最新的 */
    fun isPast(ref: String): Boolean = ref in past && live.first { it.ref == ref }.let { r -> definitions.output(r.function)?.fields.orEmpty().all { !r.has(it) || it.path in past.getValue(ref) } }

    /** 记下回答用了 [path]：当作现在的情况用，以后变了就不对了；已经带着时间的，只要没过期就一直对，只记是哪一份 */
    fun usedAs(path: String): String = if (isCurrent(path)) path else path.substringBefore('.')

    /** 时间说明在哪个路径；是最新的返回 null。不是刚上报的数字也算，见 [DataField.reported] */
    fun noteOf(path: String, field: DataField? = definitions.field(path)): String? {
        val ref = path.substringBefore('.')
        val name = field?.path ?: path.substringAfter('.', "").takeIf { ref in past && definitions.output(FactDefinitions.functionOf(ref)) == null } ?: return null
        return listOfNotNull("$ref.$PAST.${key(name)}", field?.reported?.let { "$ref.$it" }).firstOrNull { data.resolve(it) != null }
    }

    /** 能证明现在情况的字段 */
    fun isCurrent(path: String, field: DataField? = definitions.field(path)): Boolean = noteOf(path, field) == null

    /** [function] 现在的数据，新的在前。[field] 不是最新的那份不算 */
    fun current(function: String, field: String?): List<Pair<String, JsonObject>> =
        live.asReversed().filter { r -> r.function == function && (if (field == null) r.ref !in past else past[r.ref]?.containsKey(field) != true && definitions.field("${r.ref}.$field")?.reported?.let { r.result?.get(it) } == null) }.map { it.ref to it.result!! }

    private fun pastOf(r: FactStore.Record): Map<String, Long> {
        if (r.inputs.isNotEmpty()) {
            // 拿新的和旧的相比不算旧；用的全是旧的才算
            val inputs = r.inputs.map { path -> live.firstOrNull { it.ref == path.substringBefore('.') }?.let { path to pastOf(it) } }
            val times = inputs.map { it?.let { (path, p) -> p[definitions.field(path)?.path] } }
            return if (times.all { it != null }) r.result!!.keys.associateWith { times.maxOf { it!! } } else emptyMap()
        }
        val output = definitions.output(r.function) ?: return emptyMap()
        val same = all.filter { it.function == r.function && it.scope == r.scope }
        val last = same.last()
        val doubted = doubts[r.function].orEmpty()
        return output.fields.mapNotNull { f ->
            val at = r.sampled[f.path] ?: r.startedAt
            val replaced = (r !== last && !last.has(f)) || same.any { it !== r && it.has(f) && it.newer(r, f) }
            val changed = doubted[f.path]?.let { it > at } == true
            if (replaced || changed) f.path to at else null
        }.toMap()
    }

    private fun FactStore.Record.has(f: DataField): Boolean = result?.get(f.path.substringBefore('.').substringBefore("[]")) != null

    private fun FactStore.Record.newer(other: FactStore.Record, f: DataField): Boolean {
        val mine = sampled[f.path]
        val theirs = other.sampled[f.path]
        // 同一次上报查了两遍，两份都是最新的
        if (mine != null && mine == theirs) return false
        return compareValuesBy(this, other, { it.sampled[f.path] ?: it.startedAt }, { it.call }) > 0
    }

    companion object {
        /** 只在手机上用，不会给大模型 */
        const val PAST = "_past"
        private val NAME = Regex("[^A-Za-z0-9_]+")
        private fun key(path: String) = path.replace(NAME, "_")
    }
}
