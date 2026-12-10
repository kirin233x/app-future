package com.carai.app.domain.genui.agent

/**
 * 离线模式内置的 DSL 样例。和在线模式一样走 DslParser，
 * 数值全部是 $ref 引用，渲染时从 mock 工具数据中取值。
 */
object OfflineSamples {

    val STATUS_NORMAL = """
    {"type":"Column","children":[
      {"type":"StatusBadge","props":{"level":"normal","text":"${'$'}ref:vehicle.summary"}},
      {"type":"Row","children":[
        {"type":"Gauge","props":{"label":"电量","value":"${'$'}ref:vehicle.battery_pct","unit":"%","variant":"ring"}},
        {"type":"Gauge","props":{"label":"续航","value":"${'$'}ref:vehicle.range_km","unit":"km","variant":"ring"}}
      ]},
      {"type":"List","props":{"title":"车辆状态"},"children":[
        {"type":"ListItem","props":{"title":"车门","trailing":"${'$'}ref:vehicle.doors.summary"}},
        {"type":"ListItem","props":{"title":"车窗","trailing":"${'$'}ref:vehicle.windows.summary"}},
        {"type":"ListItem","props":{"title":"空调","subtitle":"车内 {{vehicle.ac.cabin_temp_c}}℃","trailing":"${'$'}ref:vehicle.ac.summary"}},
        {"type":"ListItem","props":{"title":"胎压","trailing":"正常"}}
      ]},
      {"type":"Row","children":[
        {"type":"Button","props":{"label":"开空调","style":"secondary"},"action":{"tool":"vehicle_control","args":{"command":"ac_on"}}},
        {"type":"Button","props":{"label":"闪灯鸣笛","style":"secondary"},"action":{"tool":"vehicle_control","args":{"command":"honk_flash"}}}
      ]}
    ]}
    """.trimIndent()

    val STATUS_LOW_BATTERY = """
    {"type":"Column","children":[
      {"type":"StatusBadge","props":{"level":"danger","text":"${'$'}ref:vehicle.alerts[0].text"}},
      {"type":"Gauge","props":{"label":"剩余电量","value":"${'$'}ref:vehicle.battery_pct","unit":"%","level":"danger"}},
      {"type":"Gauge","props":{"label":"预计续航","value":"${'$'}ref:vehicle.range_km","unit":"km","level":"danger"}},
      {"type":"Button","props":{"label":"查附近充电站","style":"primary"},"action":{"tool":"search_charging_stations"}},
      {"type":"Text","props":{"text":"其他状态","style":"caption"}},
      {"type":"Row","children":[
        {"type":"StatusBadge","props":{"level":"normal","text":"${'$'}ref:vehicle.doors.summary"}},
        {"type":"StatusBadge","props":{"level":"normal","text":"${'$'}ref:vehicle.ac.summary"}}
      ]}
    ]}
    """.trimIndent()

    val STATUS_TIRE_LOW = """
    {"type":"Column","children":[
      {"type":"StatusBadge","props":{"level":"warning","text":"${'$'}ref:vehicle.alerts[0].text"}},
      {"type":"Gauge","props":{"label":"左后轮胎压","value":"${'$'}ref:vehicle.tires.rear_left.pressure_kpa","max":"${'$'}ref:vehicle.tires.recommended_kpa","unit":"kPa","level":"warning"}},
      {"type":"List","props":{"title":"四轮胎压"},"children":[
        {"type":"ListItem","props":{"title":"左前","trailing":"{{vehicle.tires.front_left.pressure_kpa}} kPa"}},
        {"type":"ListItem","props":{"title":"右前","trailing":"{{vehicle.tires.front_right.pressure_kpa}} kPa"}},
        {"type":"ListItem","props":{"title":"左后","trailing":"{{vehicle.tires.rear_left.pressure_kpa}} kPa","level":"warning"}},
        {"type":"ListItem","props":{"title":"右后","trailing":"{{vehicle.tires.rear_right.pressure_kpa}} kPa"}}
      ]},
      {"type":"Text","props":{"text":"建议尽快补气，或前往附近维修点检查是否漏气","style":"caption"}},
      {"type":"Row","children":[
        {"type":"Gauge","props":{"label":"电量","value":"${'$'}ref:vehicle.battery_pct","unit":"%","variant":"ring"}},
        {"type":"Gauge","props":{"label":"续航","value":"${'$'}ref:vehicle.range_km","unit":"km","variant":"ring"}}
      ]}
    ]}
    """.trimIndent()

    val CHARGING = """
    {"type":"Column","children":[
      {"type":"Text","props":{"text":"附近充电站","style":"title"}},
      {"type":"Text","props":{"text":"共找到 {{charging.count}} 个，最近的「{{charging.nearest_name}}」距你 {{charging.nearest_distance_km}} km","style":"caption"}},
      {"type":"List","props":{"source":"${'$'}ref:charging.stations"},"children":[
        {"type":"ListItem","props":{
          "title":"{{item.name}}",
          "subtitle":"{{item.type}} · {{item.distance_km}} km · {{item.price_per_kwh}} 元/度",
          "trailing":"空闲 {{item.free}}/{{item.total}}",
          "level":"${'$'}ref:item.level"
        }}
      ]}
    ]}
    """.trimIndent()

    fun control(command: String, title: String, tip: String?) = """
    {"type":"Column","children":[
      {"type":"Text","props":{"text":"$title","style":"title"}},
      ${tip?.let { """{"type":"Text","props":{"text":"$it","style":"caption"}},""" } ?: ""}
      {"type":"VehicleControlPanel","props":{"command":"$command"}}
    ]}
    """.trimIndent()

    /** 故意写错的 DSL，演示解析器的容错和降级 */
    val BROKEN = """
    {"type":"Column","children":[
      {"type":"Text","props":{"text":"这段 DSL 故意包含错误，用于演示容错","style":"title"}},
      {"type":"Carousel","props":{"items":"${'$'}ref:vehicle.photos"}},
      {"type":"Gauge","props":{"label":"电量（模型直接写数字）","value":88,"unit":"%"}},
      {"type":"Gauge","props":{"label":"引用不存在的数据","value":"${'$'}ref:vehicle.fuel_level","unit":"L","color":"red"}},
      {"type":"StatusBadge","props":{"level":"critical","text":"胎压 180 kPa"}},
      {"type":"Text","props":{"text":12345,"style":"huge"}},
      {"type":"Button","props":{"label":"危险操作"},"action":{"tool":"delete_all_data"}},
      {"type":"Button","props":{"label":"没有绑定动作的按钮"}},
      {"type":"FancyCard","children":[
        {"type":"Text","props":{"text":"未注册容器里的子节点会被保留"}}
      ]},
      {"type":"Text","props":{"text":"续航 {{vehicle.range_km}} km（合法的模板引用）"}}
    ]}
    """.trimIndent()

    /** 不是 JSON 的输出 */
    const val NOT_JSON = "好的，您的车况良好，电量 76%。"
}
