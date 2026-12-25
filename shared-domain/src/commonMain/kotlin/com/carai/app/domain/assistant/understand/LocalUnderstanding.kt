package com.carai.app.domain.assistant.understand

import com.carai.app.domain.assistant.AssistantRegistry
import com.carai.app.domain.assistant.FunctionCall

/** 本地识别的结论 */
sealed interface LocalPlan {
    /** 把握足够，直接按顺序执行 */
    data class Run(val calls: List<FunctionCall>, val confidence: Float) : LocalPlan
    /** 有点像但不确定：交给云端，或反问用户 */
    data class Unsure(val call: FunctionCall, val confidence: Float, val problem: String? = null) : LocalPlan
    /** 「别打开空调」：明确说了不要做 */
    data class Declined(val function: String) : LocalPlan
    data object NotFound : LocalPlan
}

/**
 * 本地识别：先比对注册时写的原话和句式，再用小模型。全程不联网。
 * 「打开空调然后锁车」这类多个动作的句子，会在每一段都认得很确定时拆开执行。
 */
class LocalUnderstanding(private val registry: AssistantRegistry, private val model: IntentModel) {

    fun understand(text: String): LocalPlan {
        registry.matchExample(text)?.let { return LocalPlan.Run(listOf(FunctionCall(it.name)), 1f) }
        declined(text)?.let { return it }
        split(text)?.let { return it }
        registry.matchPattern(text)?.let { call ->
            val problem = registry[call.name]?.problem(call)
            return if (problem == null) LocalPlan.Run(listOf(call), 1f) else LocalPlan.Unsure(call, 1f, problem)
        }
        val u = model.understand(text)
        val call = u.toCall() ?: return LocalPlan.NotFound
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
        val calls = each.mapNotNull { it.toCall() }
        // 有一段拿不准就不拆：「我到车旁边了，开门」整句才是一个意思
        if (calls.size != parts.size || each.any { it.confidence < ACCEPT || CONTENT_SLOT in it.slots }) return null
        if (calls.distinctBy { it.name }.size < 2) return null
        return LocalPlan.Run(calls, each.minOf { it.confidence })
    }

    private fun Understanding.toCall(): FunctionCall? = intent?.takeIf { registry[it] != null }?.let { FunctionCall(it, slots) }

    companion object {
        /** 取值依据见 intent-model/README.md 的阈值表：到这个把握才直接执行 */
        const val ACCEPT = 0.8f
        const val MAYBE = 0.45f
        private const val MAX_ACTIONS = 3
        private const val CONTENT_SLOT = "content"
        private val NEGATION = Regex("(?:先|千万|暂时)?(?:不要|不用|不想|不需要|别)(?:再|先)?")
        private val SEPARATOR = Regex("[，,；;。]|然后|并且|顺便|同时|再把|接着|还有")
    }
}
