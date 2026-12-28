package com.carai.app.ui.toolbox.catalog

import androidx.compose.runtime.Composable
import com.carai.app.uikit.components.DataTable

@Composable
internal fun DataTableDemo() {
    DemoSection("对比") { DataTable(listOf("", "这周", "上周"), listOf(listOf("里程", "128.5 km", "140 km"), listOf("电耗", "13.9 度", "14.6 度"))) }
    DemoSection("放不下时横向滑动") {
        DataTable(
            listOf("日期", "出发地", "目的地", "里程", "百公里电耗"),
            listOf(listOf("12月23日", "科技园地下停车场 B2", "海岸城购物中心", "8.4 km", "14.2 度"), listOf("12月22日", "深圳湾公园 3 号停车场", "科技园地下停车场 B2", "21.4 km", "13.8 度")),
        )
    }
}
