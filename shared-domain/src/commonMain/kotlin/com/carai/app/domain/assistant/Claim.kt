package com.carai.app.domain.assistant

import kotlinx.serialization.json.JsonObject

/**
 * 正文里会说成事实的状态，如「车门已上锁」「解锁成功了」。和查到的数据对不上时不显示，见 `answer/NumberCheck`。
 * @param path 对应哪个字段。这个字段不是最新的时，不能拿来证明；null 表示要整份数据都是最新的
 * @param subjects 说的是什么
 * @param says 怎么说（正则，不要带分组）→ 数据里是不是这样。按顺序认：「没有上锁」要写在「上锁」前面
 */
class Claim(val path: String?, val subjects: List<String>, private vararg val says: Pair<String, (JsonObject) -> Boolean>) {
    private val pattern = Regex("(${subjects.joinToString("|")})[^，。；{}\\d]{0,8}?(?:${says.joinToString("|") { "(${it.first})" }})了?")

    /** 请求、假设、不确定的不算 */
    fun find(text: String): MatchResult? = if (NOT_SURE.containsMatchIn(text)) null else pattern.find(text)

    fun saidBy(match: MatchResult): (JsonObject) -> Boolean = says[match.groupValues.drop(2).indexOfFirst { it.isNotEmpty() }].second

    private companion object {
        val NOT_SURE = Regex("请|记得|确认|检查|可以|可能|是否|有没有|是不是|不确定|不知道|不能|无法|需要|不代表|没有核实")
    }
}
