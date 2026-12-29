package com.carai.app.domain.benefit

import com.carai.app.core.result.AppResult
import com.carai.app.core.time.AppClock
import com.carai.app.core.time.DateTimes
import com.carai.app.core.util.Formats
import com.carai.app.domain.assistant.AssistantFunction
import com.carai.app.domain.assistant.AssistantReply
import com.carai.app.domain.assistant.AssistantSkill
import com.carai.app.domain.assistant.FunctionRisk
import com.carai.app.domain.assistant.QueryOutput
import com.carai.app.domain.assistant.SkillGroup
import com.carai.app.domain.assistant.number
import com.carai.app.domain.assistant.text
import com.carai.app.domain.router.LoginRequired
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** 助手的优惠券功能：有哪些能用、哪些快到期 */
class CouponSkill(private val benefits: BenefitRepository, private val clock: AppClock) : AssistantSkill {
    override val id = "coupon"
    override val group = SkillGroup.SHOPPING
    override val functions = listOf(
        AssistantFunction(
            name = DATA_KEY, title = "查优惠券", risk = FunctionRisk.QUERY,
            description = "查询可以使用的优惠券，以及快到期的",
            examples = listOf("我有哪些优惠券", "有没有能用的券"), requires = setOf(LoginRequired),
            output = QueryOutput("可以使用的券，快到期的在前，最多 $SHOWN 张", "优惠券", validMinutes = 60, text("items[].title", "名称"), text("items[].amount", "面额"), text("items[].rule", "使用条件"), text("items[].expires", "到期时间"), text("items[].level", "状态色")),
        ) { usable() },
    )

    private suspend fun usable(): AssistantReply = when (val r = benefits.coupons(CouponStatus.USABLE, null, MAX)) {
        is AppResult.Failure -> AssistantReply.Failed(r.error.userMessage)
        is AppResult.Success -> if (r.value.items.isEmpty()) AssistantReply.Text("现在没有可用的优惠券", data = buildJsonObject { putJsonArray("items") {} }) else reply(r.value.items, more = r.value.nextKey != null)
    }

    private fun reply(list: List<Coupon>, more: Boolean): AssistantReply {
        val now = clock.nowMillis()
        val soon = list.count { it.expiresSoon(now) }
        // 快到期的排前面，超出的到页面里看
        val shown = list.sortedBy { it.expiresAtMillis }.take(SHOWN)
        val data = buildJsonObject {
            putJsonArray("items") {
                shown.forEach { c ->
                    addJsonObject {
                        put("title", c.title)
                        put("amount", Formats.price(c.amountCents))
                        put("rule", if (c.minSpendCents > 0) "满 ${Formats.price(c.minSpendCents)} 可用" else "无门槛")
                        put("expires", DateTimes.formatMillis(c.expiresAtMillis, "M月d日") + "到期")
                        put("level", if (c.expiresSoon(now)) "warning" else "normal")
                    }
                }
            }
        }
        return AssistantReply.Card("有 ${list.size}${if (more) " 多" else " "}张可用的优惠券" + if (soon > 0) "，其中 $soon 张三天内到期" else "", DATA_KEY, data, CARD)
    }

    private companion object {
        const val MAX = 20
        const val SHOWN = 4
        /** 与功能名一致，云端大模型按它引用数据 */
        const val DATA_KEY = "coupon_query"
        val CARD = """
            {"type":"Column","children":[
              {"type":"List","props":{"source":"${'$'}ref:$DATA_KEY.items"},"children":[
                {"type":"ListItem","props":{"title":"{{item.title}}","subtitle":"{{item.rule}} · {{item.expires}}","trailing":"{{item.amount}}","level":"${'$'}ref:item.level"}}]},
              {"type":"Button","props":{"label":"查看全部优惠券","style":"secondary"},"action":{"tool":"open_page","args":{"page":"优惠券"}}}
            ]}
        """.trimIndent()
    }
}
