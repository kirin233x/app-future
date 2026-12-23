package com.carai.app.ui.demo

import com.carai.app.uikit.icons.AppIcons
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.carai.app.core.region.Region
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.AppDivider
import com.carai.app.uikit.components.AppTabBar
import com.carai.app.uikit.components.AppTextField
import com.carai.app.uikit.components.CityPickerSheet
import com.carai.app.uikit.components.DatePickerSheet
import com.carai.app.uikit.components.InfoRow
import com.carai.app.uikit.components.ListItem
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.TabBarStyle
import com.carai.app.uikit.components.TabItem
import com.carai.app.uikit.util.rememberDebouncer
import com.carai.app.uikit.util.throttleClick
import com.carai.app.uikit.theme.AppColors
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/** 通用组件演示：TabBar / 日期 / 城市 / Toast / Dialog / Loading / 节流 / 防抖 */
@Page(Pages.DEMO_COMPONENTS)
internal class ComponentsDemoPage : AppPage() {
    @Composable
    override fun Content() {
        val overlay = LocalOverlay.current
        val scope = rememberCoroutineScope()
        val today = remember { graph.clock.now().toLocalDateTime(TimeZone.currentSystemDefault()).date }
        var date by remember { mutableStateOf(today) }
        var showDate by remember { mutableStateOf(false) }
        var city by remember { mutableStateOf(listOf<Region>()) }
        var showCity by remember { mutableStateOf(false) }
        var showDistrict by remember { mutableStateOf(false) }
        var tab by remember { mutableStateOf("a") }
        var throttleCount by remember { mutableStateOf(0) }
        var query by remember { mutableStateOf("") }
        var searched by remember { mutableStateOf("") }
        val debounce = rememberDebouncer(500)

        DemoScaffold("通用组件", topInset, bottomInset) {
            section("TabBar") {
                AppTabBar(
                    listOf(TabItem("a", "车辆", AppIcons.CAR), TabItem("b", "消息", AppIcons.MESSAGE, badge = "3"), TabItem("c", "服务", AppIcons.TAB_SERVICE, badge = "")),
                    tab, style = TabBarStyle.FLAT,
                ) { tab = it.key }
                InfoRow("选中", tab)
            }
            section("选择器") {
                ListItem("日期", "${date.year}-${date.monthNumber}-${date.dayOfMonth}", onClick = { showDate = true })
                AppDivider()
                ListItem("城市（省 / 市）", city.joinToString(" ") { it.name }.ifEmpty { "请选择" }, onClick = { showCity = true })
                AppDivider()
                ListItem("城市（省 / 市 / 区）", "北京 / 上海 / 深圳有区县数据", onClick = { showDistrict = true })
            }
            section("Toast / Dialog / Loading") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppButton("Toast", Modifier.weight(1f), variant = ButtonVariant.Secondary) { overlay.toast("这是一条 Toast") }
                    AppButton("确认框", Modifier.weight(1f), variant = ButtonVariant.Secondary) {
                        scope.launch { overlay.toast(if (overlay.confirm("确认解锁车辆？", "请确保车辆周围安全")) "已确认" else "已取消") }
                    }
                    AppButton("Loading", Modifier.weight(1f), variant = ButtonVariant.Secondary) {
                        scope.launch { overlay.withLoading("提交中") { delay(1500) }; overlay.toast("完成") }
                    }
                }
            }
            section("节流 / 防抖") {
                Box(
                    Modifier.fillMaxWidth().background(AppColors.brandSoft).throttleClick(1000) { throttleCount++ }.padding(14.dp),
                ) { Text("节流按钮（1 秒内只响应一次，快速连点试试）：$throttleCount") }
                AppTextField(query, { q ->
                    query = q
                    debounce { searched = q }
                }, "输入后停顿 500ms 才触发搜索", Modifier.fillMaxWidth())
                InfoRow("搜索词", searched.ifEmpty { "-" })
            }
        }

        DatePickerSheet(showDate, initial = date, onDismiss = { showDate = false }, max = LocalDate(today.year + 5, 12, 31)) {
            date = it
            showDate = false
        }
        CityPickerSheet(showCity, onDismiss = { showCity = false }, initial = city.map { it.name }) {
            city = it
            showCity = false
        }
        CityPickerSheet(showDistrict, onDismiss = { showDistrict = false }, levels = 3, initial = listOf("广东省", "深圳市", "南山区")) {
            overlay.toast(it.joinToString(" ") { r -> r.name })
            showDistrict = false
        }
    }
}
