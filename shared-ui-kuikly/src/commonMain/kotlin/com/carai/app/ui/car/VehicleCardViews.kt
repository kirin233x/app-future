package com.carai.app.ui.car

import com.carai.app.core.json.asInt
import com.carai.app.core.json.asString
import com.carai.app.core.json.path
import com.carai.app.domain.genui.binding.Binder
import com.carai.app.domain.vehicle.TirePressure
import com.carai.app.ui.genui.render.CardRenderer

/** 爱车模块的卡片组件怎么画，定义在 domain 的 `VehicleSkill.kt`，名字要一致 */
internal val vehicleCardViews: Map<String, CardRenderer> = mapOf(
    "TireBoard" to { node, data, _ ->
        val tires = Binder.array(node.props["source"], data).orEmpty().mapNotNull { t ->
            val kpa = t.path("kpa").asInt() ?: return@mapNotNull null
            TirePressure(t.path("position").asString().orEmpty(), kpa, normal = t.path("level").asString() == "normal")
        }
        TireBoard(tires)
    },
)
