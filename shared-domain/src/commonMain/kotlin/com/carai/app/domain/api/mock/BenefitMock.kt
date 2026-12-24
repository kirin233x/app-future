package com.carai.app.domain.api.mock

import com.carai.app.core.net.HttpMethod
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.time.AppClock
import com.carai.app.domain.api.authed
import com.carai.app.domain.api.body
import com.carai.app.domain.api.fail
import com.carai.app.domain.api.ok
import com.carai.app.domain.api.pageOf
import com.carai.app.domain.benefit.Coupon
import com.carai.app.domain.benefit.CouponStatus
import com.carai.app.domain.benefit.Medal
import com.carai.app.domain.session.User
import com.carai.app.domain.user.CheckIn
import com.carai.app.domain.user.PointRecord
import com.carai.app.domain.user.UpdateProfileRequest
import com.carai.app.domain.user.UserAssets

/** 资料修改、资产、优惠券与勋章。返回的券和订单共用：下单用掉、取消退回 */
internal fun MockHttpEngine.installBenefit(clock: AppClock): MutableList<Coupon> {
    val day = 86_400_000L
    val now = clock.nowMillis()
    val coupons = mutableListOf(
        Coupon("c1", "充电装备立减券", 5_000, 39_900, "充电装备可用", CouponStatus.USABLE, now + 2 * day, "carai://product_detail?id=p1"),
        Coupon("c2", "精选商城满减券", 2_000, 19_900, "全部商品可用", CouponStatus.USABLE, now + 20 * day, "carai://home?tab=mall"),
        Coupon("c3", "保养工时抵扣券", 10_000, 0, "授权服务中心可用", CouponStatus.USABLE, now + 90 * day, "carai://booking?type=maintenance"),
        Coupon("c4", "新人礼券", 1_000, 0, "全部商品可用", CouponStatus.USED, now + 5 * day),
        Coupon("c5", "国庆出行券", 3_000, 9_900, "车内用品可用", CouponStatus.EXPIRED, now - 60 * day),
    )
    val points = MutableList(28) { i ->
        val (title, n) = listOf("每日签到" to 10L, "发布动态" to 50L, "商城下单抵扣" to -500L, "完成保养" to 800L, "评论互动" to 5L)[i % 5]
        PointRecord("pt$i", title, n, now - (i + 1) * day)
    }
    // 昨天签过，今天还没签
    var checkIn = CheckIn(streak = 1, rewards = listOf(10, 10, 15, 15, 20, 20, 50))
    var balance = 12_680L
    val medals = listOf(
        Medal("m1", "初次相遇", "绑定第一辆车", 1, 1, now - 120 * day), Medal("m2", "千里之行", "累计行驶 1000 公里", 1000, 1000, now - 60 * day),
        Medal("m3", "节能先锋", "连续 7 天百公里电耗低于 13 度", 7, 7, now - 12 * day), Medal("m4", "万里长征", "累计行驶 10000 公里", 6820, 10_000),
        Medal("m5", "分享达人", "发布 10 条动态", 3, 10), Medal("m6", "绿色出行", "累计减少碳排放 1000 千克", 640, 1000),
    )
    route(HttpMethod.GET, "/user/assets") { req -> req.authed { ok(UserAssets(points = balance, coupons = coupons.count { it.status == CouponStatus.USABLE }, orders = 3)) } }
    var me = User("u_me", "车主")
    route(HttpMethod.PUT, "/user/profile") { req ->
        req.authed { req.body<UpdateProfileRequest>().let { me = me.copy(nickname = it.nickname ?: me.nickname, avatar = it.avatar ?: me.avatar) }; ok(me) }
    }
    route(HttpMethod.GET, "/user/points") { req -> req.authed { ok(points.pageOf(req)) } }
    route(HttpMethod.GET, "/user/check-in") { req -> req.authed { ok(checkIn) } }
    route(HttpMethod.POST, "/user/check-in") { req ->
        req.authed {
            if (checkIn.checkedToday) fail(40901, "今天已经签到过了")
            else {
                checkIn = checkIn.copy(streak = checkIn.streak + 1, checkedToday = true)
                balance += checkIn.todayReward
                points.add(0, PointRecord("pt_check_in", "每日签到", checkIn.todayReward, clock.nowMillis()))
                ok(checkIn)
            }
        }
    }
    route(HttpMethod.GET, "/user/coupons") { req -> req.authed { ok(coupons.filter { it.status.id == req.query("status") }.pageOf(req)) } }
    route(HttpMethod.GET, "/user/medals") { req -> req.authed { ok(medals) } }
    return coupons
}
