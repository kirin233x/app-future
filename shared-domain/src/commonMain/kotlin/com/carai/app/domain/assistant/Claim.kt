package com.carai.app.domain.assistant

import kotlinx.serialization.json.JsonObject

/**
 * 正文里会说成事实的状态，如「车门已上锁」「支付成功了」。
 *
 * **正则只用来放行**：[says] 认得出、和最新的数据又一致，才照原文显示。说到了 [subjects] 和 [roots]、但认不出或证明不了的，一律不显示。
 * 所以不用把各种说法写全：漏写的结果是少显示一句，不会把错的显示出来。
 * @param path 对应哪个字段。这个字段不是最新的时，不能拿来证明；null 表示要整份数据都是最新的
 * @param subjects 说的是什么。写成正则的，在 [words] 里补上它的关键字
 * @param says 怎么说（正则，不要带分组）→ 数据里是不是这样。按顺序认：「没有上锁」要写在「上锁」前面
 * @param roots 这几个字和 [subjects] 出现在一起，就是在说状态，如车门的「锁、开、关」
 * @param implied 前面说过这份数据以后，不写主语也算，如「车门未上锁，很安全」里的「很安全」
 * @param words [implied] 和 [subjects] 里的关键字，流式显示到这里先等一等，核对完再显示
 * @param instead 说错时换成什么，不写就是「（没有核实）」
 */
class Claim(
    val path: String?, val subjects: List<String>, private vararg val says: Pair<String, (JsonObject) -> Boolean>,
    roots: String = "", implied: String = "", val words: List<String> = emptyList(), val instead: ((JsonObject) -> String?)? = null,
) {
    private val gap = "[^，。；{\\}\\d]{0,8}?"
    private val anySubject = subjects.joinToString("|", "(", ")")
    private val how = says.map { it.first }
    private val known = regex(how.joinToString("|") { "($it)" }) { "$anySubject($gap)(?:$it)了?" }
    private val vague = regex(roots) { "$anySubject($gap)(?:$it)" }
    /** 「锁好了车门」 */
    private val inverted = regex(roots) { "(?:$it)[^，。；{\\}\\d]{0,2}?[了着]$anySubject()" }
    private val alone = regex(implied) { "()()(?:$it)" }
    private val root = regex(roots) { it }
    /** 用户问的就是它时，「锁着呢」「没关」「是的」也是在说它 */
    private val terse = regex((how + roots).filter { it.isNotEmpty() }.joinToString("|") { "(?:$it)" }) { "()()(?:^|(?<=[，。；！？,!?\\s|]))(?:已经?|还|都|是|刚刚?|目前|现在|应该)*(?:$it|(?:是的|没错|对的?|嗯|当然|有的|没有)(?=[，。！,!\\s]|$))" }
    /** 一个都没有就不用再匹配 */
    private val keys = subjects.filter { s -> s.all { it.isLetterOrDigit() } } + words

    private fun regex(what: String, build: (String) -> String): Regex? = what.takeIf { it.isNotEmpty() }?.let { Regex(build(it)) }

    init {
        require(words.isNotEmpty() || subjects.none { s -> s.any { !it.isLetterOrDigit() } }) { "主语写成正则时要写 words：$subjects" }
    }

    /** 用户是不是在问这件事，如「车门锁了吗」 */
    fun askedIn(question: String): Boolean = question.replace(ASKING, "").let { it != question && find(it, 0, touched = false, asked = false, proven = true) != null }

    /** @param keep 主语到这里为止，后面的可以换掉。[holds] 数据里是不是这样，认不出说法时为 null */
    class Found(val keep: Int, val end: Int, val holds: ((JsonObject) -> Boolean)?)

    /**
     * 从 [from] 往后找一处说法。请求、假设、不确定的不算。
     * @param touched 前面说过这份数据
     * @param asked 用户问的就是它，见 [askedIn]
     * @param proven 手头有最新的数据。没有时，「胎压过低容易爆胎」这样讲道理的不算
     */
    fun find(text: String, from: Int, touched: Boolean, asked: Boolean, proven: Boolean): Found? {
        if (!asked && keys.none { it in text }) return null
        var at = from
        while (true) {
            val sure = known?.find(text, at)
            val bare = (if (asked) terse?.find(text, at) else null) ?: alone?.takeIf { touched }?.find(text, at)
            val m = listOfNotNull(sure, vague?.find(text, at), inverted?.find(text, at), bare).minWithOrNull(compareBy({ it.range.first }, { if (it === sure) 0 else 1 })) ?: return null
            val end = m.range.last + 1
            val clause = END.find(text, end)?.range?.first ?: text.length
            if (!hedged(text, m, end, clause) && (proven || asked || stated(text, m, end, clause))) {
                val subject = m.groupValues[1].let { if (it.isNotEmpty() && text.startsWith(it, m.range.first)) m.range.first + it.length else m.range.first }
                // 「并没有真正上锁」「上锁失败」「上锁了其实没锁」：认出来的说法靠不住
                val twisted = NEGATED.containsMatchIn(m.groupValues[2]) || FAILED.containsMatchIn(text.substring(end, clause)) || root?.containsMatchIn(text.substring(end, clause)) == true ||
                    NEGATED_BEFORE.containsMatchIn(text.substring(0, m.range.first))
                val said = when {
                    m === sure -> says[m.groupValues.drop(3).indexOfFirst { it.isNotEmpty() }].second
                    m === bare -> says.firstOrNull { (how, _) -> Regex(how).containsMatchIn(m.value) }?.second
                    else -> null
                }
                return Found(text.lastIndexOf('|', end - 1).let { if (it >= subject) it + 1 else subject }, clause, said.takeUnless { twisted })
            }
            at = end
        }
    }

    private fun hedged(text: String, m: MatchResult, end: Int, clause: Int): Boolean {
        val start = text.substring(0, m.range.first).indexOfLast { it in "，。；！？\n|" } + 1
        val before = text.substring(start, end)
        return (NOT_SURE.containsMatchIn(before) && !SURE.containsMatchIn(before)) || NORM.containsMatchIn(m.groupValues[2]) || NOT_A_CLAIM.containsMatchIn(text.substring(end)) || QUESTION.containsMatchIn(text.substring(start, clause))
    }

    /** 「锁着」「已关」「车门开启。」是在说现在怎么样 */
    private fun stated(text: String, m: MatchResult, end: Int, clause: Int): Boolean =
        clause - end <= 2 || ASPECT.containsMatchIn(m.value + text.substring(end, end + 1))

    private companion object {
        val ASKING = Regex("有没有|是否|是不是|(?<=了)没有?[？?]?$|[吗呢么吧？?]+$")
        val END = Regex("[，。；！？、,;!?|\\n{]")
        val NOT_SURE = Regex("请|记得|确认|检查(?!了|过|发现|结果|显示|完)|可以(?!看|说|肯定|放心|确认|知道)|(?<!不)可能|是否|有没有|是不是|不确定|不知道|不能|无法|需要|不代表|没有核实|保持|确保|保证|为了|避免|建议|推荐")
        /** 有这些时，前面的「请」「可以」不是不确定 */
        val SURE = Regex("放心|(?<!不)能确认|可以确认|已经?确认|确认了")
        val NORM = Regex("要|应|需|该|会|怎么|如何|是否|有没有|别|再(?!次)")
        val QUESTION = Regex("怎么|如何|为什么|吗|什么|哪")
        val NEGATED = Regex("[没未不非无]")
        val NEGATED_BEFORE = Regex("[没未不](?:有|是)?$")
        val FAILED = Regex("失败|不了|不上")
        val ASPECT = Regex("[了着已没未正中还]|好$|是")
        /** 「上锁后」「开着会」「锁着的时候」说的不是现在的状态 */
        val NOT_A_CLAIM = Regex("^了?(?:[后前时吗会就于]|的(?![，。！？,!?\\s哦呢啦呀哟]|$)|之后|以后)")
    }
}
