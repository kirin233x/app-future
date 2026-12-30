package com.carai.app.domain.carsale

import com.carai.app.domain.common.ModuleContext
import com.carai.app.domain.common.ModuleGraph

/** 购车：在售车型、整车订单 */
class CarSaleGraph(private val ctx: ModuleContext) : ModuleGraph() {
    val carSaleRepository: CarSaleRepository by lazy { RemoteCarSaleRepository(ctx.apiClient) }

    val orders by lazy { CarOrders(carSaleRepository, ctx.session) }

    /** 上次看到哪一款，下次进来接着看 */
    var lastModel: String
        get() = ctx.core.accounts.current.getString(LAST_MODEL).orEmpty()
        set(value) = ctx.core.accounts.current.putString(LAST_MODEL, value)

    private companion object { const val LAST_MODEL = "car_sale.last_model" }
}
