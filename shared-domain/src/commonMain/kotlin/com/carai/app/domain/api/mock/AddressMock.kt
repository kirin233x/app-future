package com.carai.app.domain.api.mock

import com.carai.app.core.net.HttpMethod
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.domain.api.authed
import com.carai.app.domain.api.body
import com.carai.app.domain.api.fail
import com.carai.app.domain.api.ok
import com.carai.app.domain.order.Address
import com.carai.app.domain.order.Recipient

/** 收货地址簿；始终保证有且只有一个默认地址 */
internal fun MockHttpEngine.installAddress() {
    var seq = 1
    var list = listOf(Address("a1", Recipient("张三", "13800000000", "广东省深圳市南山区示例路 1 号"), isDefault = true))
    fun store(items: List<Address>, default: String?) {
        val id = default ?: items.firstOrNull { it.isDefault }?.id ?: items.firstOrNull()?.id
        list = items.map { it.copy(isDefault = it.id == id) }.sortedByDescending { it.isDefault }
    }
    route(HttpMethod.GET, "/user/addresses") { req -> req.authed { ok(list) } }
    route(HttpMethod.POST, "/user/addresses") { req ->
        req.authed {
            val a = req.body<Address>().copy(id = "a${++seq}")
            store(list + a, a.id.takeIf { a.isDefault })
            ok(list.first { it.id == a.id })
        }
    }
    route(HttpMethod.PUT, "/user/addresses/{id}") { req ->
        req.authed {
            val a = req.body<Address>().copy(id = req.path("id"))
            if (list.none { it.id == a.id }) return@authed fail(40401, "地址不存在")
            store(list.map { if (it.id == a.id) a else it }, a.id.takeIf { a.isDefault })
            ok(list.first { it.id == a.id })
        }
    }
    route(HttpMethod.DELETE, "/user/addresses/{id}") { req ->
        req.authed { store(list.filterNot { it.id == req.path("id") }, null); ok(true) }
    }
}
