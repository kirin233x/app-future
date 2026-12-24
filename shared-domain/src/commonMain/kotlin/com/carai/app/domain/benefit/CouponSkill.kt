package com.carai.app.domain.benefit

import com.carai.app.core.result.AppResult
import com.carai.app.core.time.AppClock
import com.carai.app.core.util.Formats
import com.carai.app.domain.assistant.AssistantFunction
import com.carai.app.domain.assistant.AssistantReply
import com.carai.app.domain.assistant.AssistantSkill
import com.carai.app.domain.assistant.FunctionRisk
import com.carai.app.domain.assistant.SkillGroup
import com.carai.app.domain.router.LoginRequired

/** 助手的优惠券功能：有哪些能用、哪些快到期 */
class CouponSkill(private val benefits: BenefitRepository, private val clock: AppClock) : AssistantSkill {
    override val id = "coupon"
    override val group = SkillGroup.SHOPPING
    override val functions = listOf(
        AssistantFunction(
            name = "coupon_query", title = "查优惠券", risk = FunctionRisk.QUERY,
            description = "查询可以使用的优惠券，以及快到期的",
            examples = listOf("我有哪些优惠券", "有没有能用的券"), requires = setOf(LoginRequired),
        ) { usable() },
    )

    private suspend fun usable(): AssistantReply = when (val r = benefits.coupons(CouponStatus.USABLE, null, MAX)) {
        is AppResult.Failure -> AssistantReply.Failed(r.error.userMessage)
        is AppResult.Success -> {
            val list = r.value.items
            val soon = list.count { it.expiresSoon(clock.nowMillis()) }
            if (list.isEmpty()) AssistantReply.Text("现在没有可用的优惠券")
            else AssistantReply.Text(
                "有可用的优惠券：" + list.take(SHOWN).joinToString("、") { "${it.title} ${Formats.price(it.amountCents)}" } +
                    (if (list.size > SHOWN) "等" else "") + if (soon > 0) "，其中 $soon 张三天内到期" else "",
                listOf("打开优惠券"),
            )
        }
    }

    private companion object { const val MAX = 20; const val SHOWN = 3 }
}
