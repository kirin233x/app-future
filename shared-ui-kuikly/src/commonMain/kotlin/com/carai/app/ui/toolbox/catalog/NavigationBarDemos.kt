package com.carai.app.ui.toolbox.catalog

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.uikit.components.AppTabBar
import com.carai.app.uikit.components.AppTabRow
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.EditTopBar
import com.carai.app.uikit.components.LargeTitle
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.ScrollTopBar
import com.carai.app.uikit.components.SubHeader
import com.carai.app.uikit.components.TabAction
import com.carai.app.uikit.components.TabBarDefaults
import com.carai.app.uikit.components.TabBarScrollEffect
import com.carai.app.uikit.components.TabBarStyle
import com.carai.app.uikit.components.TabItem
import com.carai.app.uikit.components.TabPager
import com.carai.app.uikit.components.TabRowStyle
import com.carai.app.uikit.components.TabScaffold
import com.carai.app.uikit.components.Text
import com.carai.app.uikit.components.TopBarAction
import com.carai.app.uikit.components.rememberScrollProgress
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.BoxScope
import com.tencent.kuikly.compose.foundation.layout.PaddingValues
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.foundation.lazy.items
import com.tencent.kuikly.compose.foundation.lazy.rememberLazyListState
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.graphics.Brush
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.dp

/** 演示页级组件用的小屏幕：固定高度、裁圆角 */
@Composable
internal fun DemoStage(height: Dp, content: @Composable BoxScope.() -> Unit) {
    Box(Modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(AppDimens.radiusCard)).background(AppColors.cardBg), content = content)
}

@Composable
internal fun DemoText(text: String, modifier: Modifier = Modifier, color: Color = AppColors.textBody) {
    Text(text, modifier, style = TextStyle(fontSize = AppFonts.body, color = color))
}

private val hues = listOf(0xFFFF8A65, 0xFF4DB6AC, 0xFF7986CB, 0xFFFFB74D, 0xFFBA68C8, 0xFF4FC3F7).map { Color(it) }

/** 彩色内容：看得出玻璃透色 */
@Composable
internal fun ColorCard(index: Int, height: Dp = 96.dp) {
    val c = hues[index % hues.size]
    Box(Modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(AppDimens.radiusBlock)).background(Brush.horizontalGradient(listOf(c, c.copy(alpha = 0.6f)))).padding(AppDimens.space3)) {
        DemoText("内容 ${index + 1}", color = Color.White)
    }
}

@Composable
internal fun TabBarStage(items: List<TabItem>) = DemoStage(440.dp) {
    var requested by remember { mutableStateOf<String?>(null) }
    TabScaffold(items, requestedKey = requested, onRequestHandled = { requested = null }) { key ->
        val list = rememberLazyListState()
        TabBarScrollEffect(list)
        LazyColumn(
            Modifier.fillMaxSize(), state = list, verticalArrangement = Arrangement.spacedBy(AppDimens.space3),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = TabBarDefaults.contentBottom(TabBarStyle.FLOATING, 0f).dp),
        ) {
            item { SubHeader(items.first { it.key == key }.title, action = "代码切到「${items.last().title}」") { requested = items.last().key } }
            items((0 until 12).toList()) { ColorCard(it + items.indexOfFirst { t -> t.key == key }) }
        }
    }
}

@Composable
internal fun TabBarOnly(items: List<TabItem>, style: TabBarStyle = TabBarStyle.FLOATING, blur: Boolean = true) {
    var key by remember { mutableStateOf(items.first().key) }
    AppTabBar(items, key, style = style, blur = blur) { key = it.key }
}

@Composable
internal fun TabBarWithAction(items: List<TabItem>) {
    val overlay = LocalOverlay.current
    var key by remember { mutableStateOf(items.first().key) }
    AppTabBar(items, key, action = TabAction(AppIcons.SPARKLE, "助手", badge = "") { overlay.toast("打开助手") }) { key = it.key }
}

@Composable
internal fun TopBarDemo() {
    val overlay = LocalOverlay.current
    val search = TopBarAction("搜索", AppIcons.SEARCH) { overlay.toast("搜索") }
    val bell = TopBarAction("消息", AppIcons.BELL, badge = "5") { overlay.toast("消息") }
    DemoSection("标准 / 双行 / 多操作 / 超长标题", plain = true) {
        listOf<@Composable () -> Unit>(
            { AppTopBar("订单", 0f, onBack = {}) },
            { AppTopBar("我的座驾", 0f, subtitle = "粤B12345 · 在线", actions = listOf(search, bell), onBack = {}) },
            { AppTopBar("新建地址", 0f, actions = listOf(TopBarAction("保存") { overlay.toast("已保存") }), onBack = {}) },
            { AppTopBar("这是一个特别特别长的页面标题会被省略", 0f, actions = listOf(search, bell), onBack = {}) },
        ).forEach { bar -> Box(Modifier.clip(RoundedCornerShape(AppDimens.radiusBlock))) { bar() } }
    }
    DemoSection("编辑态", plain = true) {
        Box(Modifier.clip(RoundedCornerShape(AppDimens.radiusBlock))) { EditTopBar("编辑资料", 0f, { overlay.toast("取消") }, subtitle = "有 2 处修改") { overlay.toast("已保存") } }
        Box(Modifier.clip(RoundedCornerShape(AppDimens.radiusBlock))) { EditTopBar("编辑资料", 0f, {}, confirmEnabled = false) {} }
    }
    DemoSection("大标题：上滑折叠", plain = true) {
        DemoStage(300.dp) {
            val list = rememberLazyListState()
            LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
                item { LargeTitle("消息中心", 0f, subtitle = "3 条未读") }
                items((0 until 8).toList()) { ColorCard(it, 72.dp) }
            }
            ScrollTopBar("消息中心", 0f, rememberScrollProgress(list), actions = listOf(search), onBack = {})
        }
    }
    DemoSection("沉浸头图：透明渐显", plain = true) {
        DemoStage(300.dp) {
            val list = rememberLazyListState()
            LazyColumn(Modifier.fillMaxSize(), state = list, verticalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
                item {
                    Box(Modifier.fillMaxWidth().height(190.dp).background(Brush.verticalGradient(listOf(Color(0xFF26418F), Color(0xFF7BA6E8)))).padding(16.dp), contentAlignment = Alignment.BottomStart) {
                        Text("周末自驾路线", style = TextStyle(fontSize = AppFonts.title, color = Color.White, fontWeight = FontWeight.Bold))
                    }
                }
                items((0 until 8).toList()) { Box(Modifier.padding(horizontal = 16.dp)) { ColorCard(it, 72.dp) } }
            }
            ScrollTopBar("周末自驾路线", 0f, rememberScrollProgress(list, 120.dp), onMedia = true, actions = listOf(TopBarAction("分享", AppIcons.SHARE) {}), onBack = {})
        }
    }
}

@Composable
internal fun TabsDemo() {
    val many = listOf("全部", "车内用品", "充电装备", "露营", "养护", "数码", "儿童安全", "改装")
    DemoSection("下划线 · 等分 · 角标") {
        var i by remember { mutableStateOf(0) }
        AppTabRow(listOf("待付款", "待发货", "待收货", "评价"), i, badges = mapOf(1 to "2", 3 to "")) { i = it }
    }
    DemoSection("下划线 · 可滚动，选中居中") {
        var i by remember { mutableStateOf(1) }
        AppTabRow(many, i, scrollable = true) { i = it }
    }
    DemoSection("胶囊") {
        var i by remember { mutableStateOf(0) }
        AppTabRow(many, i, scrollable = true, style = TabRowStyle.CAPSULE) { i = it }
    }
    DemoSection("与翻页联动（左右滑）", plain = true) {
        DemoStage(220.dp) {
            TabPager(listOf("推荐", "关注的车友", "资讯"), badges = mapOf(1 to "")) { p -> Box(Modifier.fillMaxSize().padding(16.dp)) { ColorCard(p, 140.dp) } }
        }
    }
}
