package com.carai.app.domain.carsale

import com.carai.app.core.cache.KeptData
import com.carai.app.domain.common.ModuleContext
import com.carai.app.domain.common.ModuleGraph

/** 购车：在售车型、整车订单 */
class CarSaleGraph(private val ctx: ModuleContext) : ModuleGraph() {
    internal val carSaleRepository: CarSaleRepository by lazy { RemoteCarSaleRepository(ctx.apiClient) }

    private val language = { ctx.core.i18n.language.value }

    /** 在售车型，全 App 共用一份。页面里用 `rememberKept(graph.carSale.models)` */
    val models by lazy { KeptData(language, ctx.core.clock) { carSaleRepository.models() } }

    val orders by lazy { CarOrders(carSaleRepository, ctx.session, ctx.core.clock, language) }

    val wishes by lazy { WishList(ctx.core.accounts, ctx.core.clock, ctx.session) }

    /** 上次看到哪一款，下次进来接着看 */
    var lastModel: String
        get() = ctx.core.accounts.current.getString(LAST_MODEL).orEmpty()
        set(value) = ctx.core.accounts.current.putString(LAST_MODEL, value)

    private companion object { const val LAST_MODEL = "car_sale.last_model" }
}
