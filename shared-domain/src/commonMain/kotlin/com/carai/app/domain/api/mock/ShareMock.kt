package com.carai.app.domain.api.mock

import com.carai.app.core.mask.Masker
import com.carai.app.core.net.HttpMethod
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.core.time.AppClock
import com.carai.app.domain.api.authed
import com.carai.app.domain.api.body
import com.carai.app.domain.api.fail
import com.carai.app.domain.api.ok
import com.carai.app.domain.vehicle.ShareInvite
import com.carai.app.domain.vehicle.SharePermission
import com.carai.app.domain.vehicle.ShareRequest
import com.carai.app.domain.vehicle.ShareState
import com.carai.app.domain.vehicle.ShareUpdate
import com.carai.app.domain.vehicle.Vehicle
import com.carai.app.domain.vehicle.VehicleFeature
import com.carai.app.domain.vehicle.VehicleRole
import com.carai.app.domain.vehicle.VehicleShare

private const val DAY = 86_400_000L
private const val MAX_SHARES = 5

/** 用车授权：默认车辆已授权给两个人，另有一条别人发来的邀请；[garage] 与车辆接口共用 */
internal fun MockHttpEngine.installShare(clock: AppClock, garage: MutableList<Vehicle>) {
    val now = clock.nowMillis()
    val shares = hashMapOf(
        garage.first().vin to listOf(
            VehicleShare("s1", "小周", "139****5678", SharePermission.entries.map { it.id }, state = ShareState.ACTIVE),
            VehicleShare("s2", "代驾王师傅", "137****0021", listOf(SharePermission.CONTROL.id), now - 3 * DAY, ShareState.EXPIRED),
        ),
    )
    val invites = mutableListOf(ShareInvite("i1", "老王", "CarAI X1", "粤B67890", listOf(SharePermission.CONTROL.id, SharePermission.LOCATION.id), now + 7 * DAY))
    var seq = 0

    route(HttpMethod.GET, "/vehicles/{vin}/shares") { req -> req.authed { ok(shares[req.path("vin")].orEmpty()) } }
    route(HttpMethod.POST, "/vehicles/{vin}/shares") { req ->
        req.authed {
            val r = req.body<ShareRequest>()
            val old = shares[req.path("vin")].orEmpty()
            val phone = Masker.phone(r.phone)
            val valid = old.filter { it.state == ShareState.ACTIVE || it.state == ShareState.PENDING }
            when {
                valid.any { it.phone == phone } -> fail(40901, "已经授权过这个手机号了")
                valid.size >= MAX_SHARES -> fail(40902, "最多授权 $MAX_SHARES 个人，请先移除不用的")
                else -> ok(VehicleShare("s_${++seq}", r.name, phone, r.permissions, r.untilMillis).also { shares[req.path("vin")] = listOf(it) + old })
            }
        }
    }
    route(HttpMethod.PUT, "/vehicles/{vin}/shares/{id}") { req ->
        req.authed {
            val r = req.body<ShareUpdate>()
            val list = shares[req.path("vin")].orEmpty()
            val old = list.firstOrNull { it.id == req.path("id") } ?: return@authed fail(40401, "授权已被移除")
            // 已到期的改了期限就重新生效
            val new = old.copy(permissions = r.permissions, untilMillis = r.untilMillis, state = if (old.state == ShareState.EXPIRED) ShareState.ACTIVE else old.state)
            shares[req.path("vin")] = list.map { if (it.id == new.id) new else it }
            ok(new)
        }
    }
    route(HttpMethod.DELETE, "/vehicles/{vin}/shares/{id}") { req ->
        req.authed { shares[req.path("vin")] = shares[req.path("vin")].orEmpty().filterNot { it.id == req.path("id") }; ok(true) }
    }
    route(HttpMethod.GET, "/vehicle-invites") { req -> req.authed { ok(invites.toList()) } }
    route(HttpMethod.POST, "/vehicle-invites/{id}/accept") { req ->
        req.authed {
            val i = invites.firstOrNull { it.id == req.path("id") } ?: return@authed fail(40401, "邀请已失效，请让车主重新发送")
            invites -= i
            ok(
                Vehicle(
                    "LCARX200000000002", "${i.ownerName}的车", i.model, i.plate, features = BASIC_FEATURES,
                    role = VehicleRole.GUEST, ownerName = i.ownerName, permissions = i.permissions, accessUntilMillis = i.untilMillis,
                ).also { garage += it },
            )
        }
    }
    route(HttpMethod.POST, "/vehicle-invites/{id}/decline") { req -> req.authed { ok(invites.removeAll { it.id == req.path("id") }) } }
}
