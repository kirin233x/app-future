package com.carai.app.domain.assistant.understand

import com.carai.app.domain.assistant.AssistantRegistry
import com.carai.app.domain.assistant.FunctionCall
import com.carai.app.domain.assistant.FunctionRisk

/** 本地识别的结论 */
sealed interface LocalPlan {
    /** 把握足够，直接按顺序执行。[readOnly]：用户在问原因或结果，[calls] 只有查询，整轮都不能执行别的 */
    data class Run(val calls: List<FunctionCall>, val confidence: Float, val readOnly: Boolean = false) : LocalPlan
    /** 在问原因或结果（[Inquiry]），本地没有对得上的查询。同样整轮只读 */
    data object Inquire : LocalPlan
    /** 有点像但不确定：交给云端，或反问用户 */
    data class Unsure(val call: FunctionCall, val confidence: Float, val problem: String? = null) : LocalPlan
    /** 「别打开空调」：明确说了不要做 */
    data class Declined(val function: String) : LocalPlan
    data object NotFound : LocalPlan
}

/** 是哪一步得出的结论，排在前面的优先 */
enum class LocalSource { INQUIRY, EXAMPLE, DECLINED, SPLIT, PATTERN, MODEL }

/** 结论和它的来历，联调用。[guess] 是小模型的原始输出，走到最后一步才有 */
data class LocalExplanation(val plan: LocalPlan, val source: LocalSource, val guess: Understanding? = null)

/**
 * 本地识别：先比对注册时写的原话和句式，再用小模型。全程不联网。
 * 「打开空调然后锁车」这类多个动作的句子，会在每一段都认得很确定时拆开执行。
 */
class LocalUnderstanding(private val registry: AssistantRegistry, private val model: IntentModel) {

    fun understand(text: String): LocalPlan = explain(text).plan

    fun explain(text: String): LocalExplanation {
        inquiry(text)?.let { return LocalExplanation(it, LocalSource.INQUIRY) }
        registry.matchExample(text)?.let { return LocalExplanation(LocalPlan.Run(listOf(FunctionCall(it.name)), 1f), LocalSource.EXAMPLE) }
        declined(text)?.let { return LocalExplanation(it, LocalSource.DECLINED) }
        split(text)?.let { return LocalExplanation(it, LocalSource.SPLIT) }
        registry.matchPattern(text)?.let { call ->
            val problem = registry[call.name]?.problem(call)
            return LocalExplanation(if (problem == null) LocalPlan.Run(listOf(call), 1f) else LocalPlan.Unsure(call, 1f, problem), LocalSource.PATTERN)
        }
        chain(registry.clean(text))?.takeIf { it.size in 2..MAX_ACTIONS && it.distinctBy { c -> c.name }.size == it.size }
            ?.let { return LocalExplanation(LocalPlan.Run(it, 1f), LocalSource.SPLIT) }
        val guess = model.understand(text)
        val plan = judge(guess, text)
        // 只听出其中一个动作就执行，用户会以为另一个（如锁车）也做了
        if (plan is LocalPlan.Run && saysMore(registry.clean(text), plan.calls.single().name)) {
            return LocalExplanation(LocalPlan.Unsure(plan.calls.single(), plan.confidence, "一次说了几件事，我没听全"), LocalSource.MODEL, guess)
        }
        return LocalExplanation(plan, LocalSource.MODEL, guess)
    }

    /** 问原因或结果时只找查询。先看有没有专门解释它的，再看是不是查询的原话，否则听模型的 */
    private fun inquiry(text: String): LocalPlan? {
        if (!Inquiry.mentioned(text)) return null
        val said = registry.matchExample(text)?.let { FunctionCall(it.name) } ?: registry.matchPattern(text)
        // 「搜索为什么冬天续航短」：问的话是要搜的内容，不是问助手
        if (said != null && said.args.values.any(Inquiry::mentioned)) return null
        val call = explained(text) ?: said ?: model.understand(text).takeIf { it.confidence >= ACCEPT }?.toCall(text)
        return call?.takeIf { registry[it.name]?.risk == FunctionRisk.QUERY && registry[it.name]?.problem(it) == null }?.let { LocalPlan.Run(listOf(it), 1f, readOnly = true) } ?: LocalPlan.Inquire
    }

    private fun explained(text: String): FunctionCall? = registry.functions.firstOrNull { it.explains?.invoke(text) == true }?.let { Understanding(it.name, 1f).toCall(text) }

    private fun judge(u: Understanding, said: String): LocalPlan {
        val call = u.toCall(said) ?: return LocalPlan.NotFound
        // 「充到80就停」被认成空调 80 度：值不合理说明多半听错了，把握再高也不执行
        val problem = registry[call.name]?.problem(call)
        return when {
            problem != null && u.confidence >= MAYBE -> LocalPlan.Unsure(call, u.confidence, problem)
            u.confidence >= ACCEPT -> LocalPlan.Run(listOf(call), u.confidence)
            u.confidence >= MAYBE -> LocalPlan.Unsure(call, u.confidence)
            else -> LocalPlan.NotFound
        }
    }

    /** 否定词加上功能原话才算；「别打扰我」「别屏蔽活动消息」是另一个功能的说法，照常往下认 */
    private fun declined(text: String): LocalPlan? {
        val said = registry.clean(text)
        val rest = said.drop(NEGATION.matchAt(said, 0)?.value?.length ?: return null).removeSuffix("了")
        return registry.matchExample(rest)?.takeIf { f -> f.params.none { it.required } }?.let { LocalPlan.Declined(it.name) }
    }

    private fun split(text: String): LocalPlan.Run? {
        val parts = text.split(SEPARATOR).map { it.trim() }.filter { it.length >= 2 }
        if (parts.size !in 2..MAX_ACTIONS) return null
        val each = parts.map { p -> registry.matchPattern(p)?.let { Understanding(it.name, 1f, it.args) } ?: model.understand(p) }
        val calls = each.mapIndexedNotNull { i, u -> u.toCall(parts[i]) }
        // 有一段拿不准就不拆：「我到车旁边了，开门」整句才是一个意思
        if (calls.size != parts.size || each.any { it.confidence < ACCEPT || CONTENT_SLOT in it.slots }) return null
        if (calls.distinctBy { it.name }.size < 2) return null
        return LocalPlan.Run(calls, each.minOf { it.confidence })
    }

    /**
     * 「锁车关空调」「锁车开空调 26 度」：中间没有停顿词。整句必须完全由各功能的 chain 短句拼成，
     * 多一个字（「没」「吗」「别」）就不算；只有最后一个动作可以带参数，由小模型取。
     */
    private fun chain(said: String): List<FunctionCall>? {
        val (f, phrase) = registry.functions.flatMap { f -> f.chain.filter(said::startsWith).map { f to it } }.maxByOrNull { it.second.length } ?: return null
        val rest = said.drop(phrase.length).replace(LINK, "")
        if (rest.isEmpty()) return listOf(FunctionCall(f.name))
        chain(rest)?.let { return listOf(FunctionCall(f.name)) + it }
        val u = model.understand(said)
        val call = u.toCall(said)?.takeIf { u.confidence >= ACCEPT && it.name == f.name && it.args.isNotEmpty() && f.problem(it) == null } ?: return null
        // 参数后面还有别的话，说明没听全
        return listOf(call).takeIf { rest.replace(" ", "").let { r -> call.args.values.any { v -> r.startsWith(v.replace(" ", "")) && r.length <= v.length + MAX_UNIT } } }
    }

    /** [said] 听成了 [name]，但开头或结尾还有另一个 chain 命令。去掉它剩下的仍然是 [name]，才说明真的是两件事：「解锁车」里没有「锁车」 */
    private fun saysMore(said: String, name: String): Boolean {
        if (registry[name]?.chain.isNullOrEmpty()) return false
        val others = registry.functions.filter { it.name != name }.flatMap { it.chain }
        val rests = others.filter { said.startsWith(it) }.map { said.drop(it.length) } + others.filter { said.endsWith(it) }.map { said.dropLast(it.length) }
        return rests.any { rest -> rest.length >= 2 && model.understand(rest).let { it.intent == name && it.confidence >= ACCEPT } }
    }

    /** [said] 是模型听的那句话，模型没取出来的参数再从里面找 */
    private fun Understanding.toCall(said: String): FunctionCall? {
        val f = registry[intent ?: return null] ?: return null
        val found = f.params.filter { it.name !in slots }.mapNotNull { p -> p.find(said)?.let { p.name to it } }
        return FunctionCall(f.name, slots + found)
    }

    companion object {
        /** 取值依据见 intent-model/README.md 的阈值表：到这个把握才直接执行 */
        const val ACCEPT = 0.8f
        const val MAYBE = 0.45f
        private const val MAX_ACTIONS = 3
        /** 参数后面的单位，如「26 度」「26 摄氏度」 */
        private const val MAX_UNIT = 3
        private val LINK = Regex("^[\\s、]*(?:再|并|和)?\\s*")
        private const val CONTENT_SLOT = "content"
        private val NEGATION = Regex("(?:先|千万|暂时)?(?:不要|不用|不想|不需要|别)(?:再|先)?")
        private val SEPARATOR = Regex("[，,；;。]|然后|并且|顺便|同时|再把|接着|还有")
    }
}
