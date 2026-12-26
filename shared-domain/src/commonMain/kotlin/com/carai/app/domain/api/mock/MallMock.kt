package com.carai.app.domain.api.mock

import com.carai.app.core.i18n.text
import com.carai.app.domain.api.authed
import com.carai.app.domain.api.body
import com.carai.app.domain.mall.ProductFavoriteRequest
import com.carai.app.core.net.HttpMethod
import com.carai.app.core.net.MockHttpEngine
import com.carai.app.domain.api.fail
import com.carai.app.domain.api.ok
import com.carai.app.domain.api.pageOf
import com.carai.app.domain.mall.MallBanner
import com.carai.app.domain.mall.MallCategory
import com.carai.app.domain.mall.MallHome
import com.carai.app.domain.mall.Product

/** 商城：首页配置 + 商品；返回商品供订单使用 */
internal fun MockHttpEngine.installMall(reviews: MockReviews): List<Product> {
    fun categories() = listOf(
        MallCategory("interior", text("车内用品", "Interior").value, "seat"), MallCategory("charge", text("充电装备", "Charging").value, "charge"),
        MallCategory("camp", text("露营", "Camping").value, "heat"), MallCategory("care", text("养护", "Care").value, "wrench"),
        MallCategory("digital", text("数码", "Digital").value, "camera"), MallCategory("life", text("生活", "Lifestyle").value, "heart"),
        MallCategory("tire", text("轮胎", "Tires").value, "tire"), MallCategory("points", text("积分兑换", "Rewards").value, "star"),
    )
    val names = listOf("磁吸车载手机支架", "便携交流充电枪 7kW", "车载冰箱 20L", "防晒遮阳帘套装", "四季通用脚垫", "户外电源 1000W", "车载香薰", "无线充电垫")
    val products = List(48) { i ->
        val price = 4_900L + (i * 7_310L) % 200_000
        Product(
            id = "p$i", title = names[i % names.size] + if (i >= names.size) " 第 ${i / names.size + 1} 代" else "",
            imageUrl = "https://picsum.photos/seed/goods$i/600/600",
            priceCents = price, originalCents = if (i % 3 == 0) price * 13 / 10 else null, points = if (i % 4 == 1) 500L * (i % 5 + 1) else null,
            tags = listOfNotNull("官方".takeIf { i % 2 == 0 }, "新品".takeIf { i < 6 }),
            categoryId = categories()[i % categories().size].id,
            description = "原厂适配，安装简单，支持 7 天无理由退换。（Mock 商品，图片为占位图）",
            images = List(3) { n -> "https://picsum.photos/seed/goods$i-$n/800/800" },
            specs = listOf("曜石黑", "冰川白", "星辰银").take(1 + i % 3),
            // 脚垫适配默认的车，遮阳帘不适配
            fitModels = when (i % names.size) { 3 -> listOf("CarAI X7"); 4 -> listOf("CarAI S1"); else -> emptyList() },
        )
    }
    route(HttpMethod.GET, "/mall/home") {
        ok(MallHome(
            banners = listOf(
                MallBanner("https://picsum.photos/seed/banner1/960/400", text("充电装备专场", "Charging gear sale").value, "carai://product_detail?id=p1"),
                MallBanner("https://picsum.photos/seed/banner2/960/400", text("预约试驾有礼", "Gifts for test drives").value, "carai://booking?type=test_drive"),
                MallBanner("https://picsum.photos/seed/banner3/960/400", text("附近充电站", "Chargers nearby").value, "carai://charging_stations"),
            ),
            categories = categories(), notice = text("下单满 199 元包邮，积分可抵现", "Free shipping over ¥199. Pay with points.").value,
        ))
    }
    // 必须在同名后缀的路由之前登记，见 MockHttpEngine.route
    route(HttpMethod.GET, "/search/products") { req ->
        val q = req.query("q").orEmpty()
        val names = categories().filter { q in it.name }.map { it.id }
        ok(products.filter { q in it.title || it.categoryId in names }.pageOf(req))
    }
    route(HttpMethod.GET, "/products") { req ->
        val category = req.query("category")
        ok(products.filter { category == null || it.categoryId == category }.pageOf(req))
    }
    val favorites = mutableListOf<String>()
    fun mark(p: Product) = reviews.summarize(p).copy(favorited = p.id in favorites)
    route(HttpMethod.GET, "/user/favorite-products") { req -> req.authed { ok(favorites.asReversed().mapNotNull { id -> products.firstOrNull { it.id == id }?.let(::mark) }.pageOf(req)) } }
    route(HttpMethod.PUT, "/products/{id}/favorite") { req ->
        req.authed {
            products.firstOrNull { it.id == req.path("id") }?.let { p ->
                favorites -= p.id
                if (req.body<ProductFavoriteRequest>().favorited) favorites += p.id
                ok(mark(p))
            } ?: fail(40401, "商品已下架")
        }
    }
    route(HttpMethod.GET, "/products/{id}") { req -> products.firstOrNull { it.id == req.path("id") }?.let { ok(mark(it)) } ?: fail(40401, "商品已下架") }
    return products
}
