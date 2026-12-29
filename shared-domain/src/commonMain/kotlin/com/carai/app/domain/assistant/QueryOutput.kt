package com.carai.app.domain.assistant

import com.carai.app.core.mask.Masker
import com.carai.app.domain.genui.binding.Binder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

enum class FieldType(val title: String) { NUMBER("数字"), TEXT("文字"), FLAG("是或否") }

/**
 * 查询结果里的一个字段。
 * @param path 在 [AssistantReply.data] 里的位置；数组写 `days[].distance_km`
 * @param unit 数字的单位。单位不同的两个数不能相减，见 `Calculator`；回答里的单位也按它写，见 `NumberCheck`
 * @param also 除了 [title] 以外，回答里还会怎么称呼它，如「花费」也叫「电费」
 * @param reported 不是刚上报的时候，上报时间在哪个字段，写成「（10:32 上报）」。引用这个数字时会自动带上
 * @param observed 这个数是什么时候采样的（毫秒），在 [AssistantReply.data] 的哪个位置，不用登记成字段。不写就按发出查询的时间
 * @param say 客户端写的完整说法，`%s` 是值。模型用「事实」块、或在高风险的回答里引用时，显示的就是它
 * @param level 这个值要不要紧：normal / warning / danger。模型给的颜色不一样时按这里的；不登记就由模型定
 * @param levelPath 严重程度写在同一项的哪个字段，如 `tires[].level`，用在一列数据里
 * @param named 回答里写了它的名称，后面就只能是它。数字都是；文字只有状态这类才是
 */
class DataField(
    val path: String, val title: String, val type: FieldType, val unit: String = "",
    also: List<String> = emptyList(), val reported: String? = null, val observed: String? = null, val named: Boolean = type == FieldType.NUMBER,
    val say: String = if (type == FieldType.NUMBER) "$title %s" else "$title：%s", val level: ((JsonPrimitive) -> String?)? = null, val levelPath: String? = null,
) {
    val names = listOf(title) + also

    fun isCalled(name: String) = names.any { it.endsWith(name) || name.endsWith(it) }
}

fun number(path: String, title: String, unit: String = "", vararg also: String, reported: String? = null, observed: String? = null, level: ((JsonPrimitive) -> String?)? = null, levelPath: String? = null) =
    DataField(path, title, FieldType.NUMBER, unit, also.toList(), reported, observed, level = level, levelPath = levelPath)
/** 车门、空调这类状态 */
fun state(path: String, title: String, observed: String? = null, level: ((JsonPrimitive) -> String?)? = null) = DataField(path, title, FieldType.TEXT, observed = observed, named = true, say = "$title%s", level = level)
fun text(path: String, title: String, observed: String? = null, say: String = "$title：%s", level: ((JsonPrimitive) -> String?)? = null) = DataField(path, title, FieldType.TEXT, observed = observed, say = say, level = level)
fun flag(path: String, title: String) = DataField(path, title, FieldType.FLAG)

/**
 * 一个查询能给出什么数据。大模型按它引用和组合，所以要写真实情况。
 * **给云端的只有这里登记的字段**：默认卡片上的那句话、出错的原文、没登记的字段都只在手机上显示。
 * 要让大模型知道的结论，由业务代码写成一个字段（如 `note`），里面不能有别人写的文字。
 * @param covers 数据的时间范围和口径，如「近 7 天，含今天」
 * @param source 数据从哪里来
 * @param validMinutes 过多久就不能当作现在的情况，到时间大模型就引用不到了，见 `Conversation`。
 *   null 表示一段时间的历史数据：以后也能引用，但只说明**截至查询时刻**（今天、近 7 天之后还会增加）
 * @param access 除了登录、绑车以外还要什么权限
 * @param fields **只有写在这里的字段才会交给大模型**，车架号、位置、手机号这类不要写
 * @param claims 正文里哪些说法要和这份数据对得上
 * @param scope 哪些参数决定查的是哪份数据，默认全部。范围相同的几次查询里只有最新的能当作现在的；「问哪一项」这种不影响结果的参数不要算
 * @param doubts 哪些字段在什么时候之后可能变了（字段的 path → 时间），如刚控制过车门。更早的数据不能再当作现在的。回答边显示边问，要很快
 * @param strict 高风险（控车结果、支付）：模型的文字不能当结论，只显示它引用的字段，句子由客户端按 [DataField.say] 写
 */
class QueryOutput(val covers: String, val source: String, val validMinutes: Int?, vararg val fields: DataField, val access: String = "", val claims: List<Claim> = emptyList(),
    val scope: List<String>? = null, val doubts: () -> Map<String, Long> = { emptyMap() }, val strict: Boolean = false,
) {
    private val types = fields.associate { it.path to it.type }

    /** 给大模型的说明，接在功能描述后面 */
    fun describe(): String = "。数据：$covers" + (if (validMinutes != null) "，$validMinutes 分钟内有效" else "，截至查询时刻") + "。字段：" +
        fields.joinToString("；") { "${it.path} ${it.title}${if (it.unit.isEmpty()) "" else "（${it.unit}）"}" } + if (strict) "。只引用这些字段，自己写的结论不会显示" else ""

    /** 只留登记过、类型对得上的字段。没有的就是没有，不补 0 */
    fun only(data: JsonObject): JsonObject = pick(data, "") as? JsonObject ?: JsonObject(emptyMap())

    /** 在 [queriedAt] 查到的，什么时候起不能再用 */
    fun expiresAt(queriedAt: Long): Long? = validMinutes?.let { queriedAt + it * 60_000L }

    /** 交给大模型的样子：登记过的字段，加上查询时间 */
    fun give(reply: AssistantReply, asOf: String): JsonObject = buildJsonObject {
        val given = reply.data?.let(::only).orEmpty()
        given.forEach { (k, v) -> put(k, v) }
        if (given.isEmpty()) put(NOTE, "没有查到数据")
        put(AS_OF, asOf)
    }

    /** 登记过的文字也可能是别人写的（物流动态里有快递员的电话），电话、车架号照样脱敏 */
    private fun pick(e: JsonElement, path: String): JsonElement? = when (e) {
        is JsonNull -> null
        is JsonObject -> JsonObject(e.mapNotNull { (k, v) -> pick(v, if (path.isEmpty()) k else "$path.$k")?.let { k to it } }.toMap()).takeIf { it.isNotEmpty() || path.isEmpty() }
        is JsonArray -> JsonArray(e.mapNotNull { pick(it, "$path[]") }).takeIf { a -> a.isNotEmpty() || types.keys.any { it.startsWith("$path[]") } }
        is JsonPrimitive -> when (types[path]) {
            FieldType.NUMBER -> e.takeIf { !e.isString && Binder.asNumber(e) != null }
            FieldType.TEXT -> if (e.isString) JsonPrimitive(Masker.maskText(e.content)) else null
            FieldType.FLAG -> e.takeIf { e.booleanOrNull != null }
            null -> null
        }
    }

    companion object {
        const val AS_OF = "as_of"
        /** 业务代码写的说明，登记成字段才会给大模型 */
        const val NOTE = "note"
    }
}
