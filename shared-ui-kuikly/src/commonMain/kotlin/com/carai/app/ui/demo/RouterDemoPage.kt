package com.carai.app.ui.demo

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.carai.app.core.router.LinkSource
import com.carai.app.core.router.RouteEntry
import com.carai.app.core.router.RouteTransition
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.HintText
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.ListItem
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.throttleClick
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page
import kotlinx.coroutines.launch

/**
 * 路由演示。参数：`level` 第几层（同一页面反复入栈，用来看 backTo）；`mode=pick` 作为「选一个值返回」的页面。
 */
@Page(Pages.DEMO_ROUTER)
internal class RouterDemoPage : AppPage() {
    private val level: Int get() = params.optString("level").toIntOrNull() ?: 1

    @Composable
    override fun Content() = if (params.optString("mode") == "pick") Picker() else Demo()

    @Composable
    private fun Demo() {
        val overlay = LocalOverlay.current
        val scope = rememberCoroutineScope()
        val stack by Router.core.stackFlow.collectAsState(Router.stack)
        var city by remember { mutableStateOf("未选择") }

        DemoScaffold("路由 · 第 $level 层", topInset, bottomInset) {
            section("当前页面栈") { StackView(stack.entries) }
            section("打开") {
                ButtonRow("右滑" to { next(RouteTransition.SLIDE) }, "底部弹出" to { next(RouteTransition.BOTTOM) })
                ButtonRow("淡入" to { next(RouteTransition.FADE) }, "无动画" to { next(RouteTransition.NONE) })
                ButtonRow("替换当前页" to { Router.replace(Pages.DEMO_ROUTER, mapOf("level" to level)) }, "连点三次只开一页" to { repeat(3) { next(null) } })
                ButtonRow("需要登录的页面" to { Router.push(Pages.PROFILE) }, "原生页面" to { Router.push(Pages.NATIVE_PROFILE, mapOf("from" to "router")) })
            }
            section("返回") {
                ButtonRow("back()" to { Router.back() }, "backTo(2)" to { Router.backTo(2) })
                ButtonRow("toMain()" to { Router.toMain() }, "toMain(\"me\")" to { Router.toMain("me") })
                ButtonRow("退到工具箱" to { if (!Router.backTo(Pages.TOOLBOX)) overlay.toast("工具箱不在栈里") }, "backTo(99)" to { Router.backTo(99) })
            }
            section("带结果返回") {
                ListItem("选择城市", city, onClick = {
                    scope.launch {
                        val picked = Router.pushForResult<String>(Pages.DEMO_ROUTER, mapOf("mode" to "pick"), RouteTransition.BOTTOM)
                        city = picked ?: "已取消"
                    }
                })
                HintText("手势返回、系统返回键、被清栈都会得到「已取消」")
            }
            section("Deep Link（模拟扫码打开）") {
                EXTERNAL_LINKS.forEach { (title, url) -> LinkItem(title, url) { if (!Router.openUrl(url, LinkSource.SCAN)) overlay.toast("不是本 App 的链接") } }
            }
            section("页面名写错") {
                AppButton("push(\"typo_page\")", Modifier.fillMaxWidth(), variant = ButtonVariant.Secondary) { Router.push("typo_page") }
            }
        }
    }

    private fun next(transition: RouteTransition?) { Router.push(Pages.DEMO_ROUTER, mapOf("level" to level + 1), transition) }

    @Composable
    private fun Picker() {
        DemoScaffold("选择城市", topInset, bottomInset) {
            section("点一个城市，结果交回上一页") {
                listOf("北京", "上海", "深圳", "成都").forEach { name -> ListItem(name, onClick = { Router.back(name) }) }
            }
        }
    }

    private companion object {
        val EXTERNAL_LINKS = listOf(
            "帖子详情" to "https://app.example.com/post/p1",
            "预约试驾（需登录）" to "https://app.example.com/booking/test_drive",
            "回主页并切到「服务」" to "carai://home?tab=service",
            "内部页面，不允许外部打开" to "carai://debug",
            "未知路径" to "https://app.example.com/activity/2027",
            "别人的域名" to "https://other.example.org/post/p1",
        )
    }
}

/** 栈顶在上，和看到的层叠顺序一致 */
@Composable
private fun StackView(entries: List<RouteEntry>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        entries.asReversed().forEachIndexed { i, e ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${entries.size - i}", Modifier.width(24.dp), style = TextStyle(fontSize = AppFonts.caption, color = AppColors.textSecondary))
                Text(
                    e.page + (e.params["level"]?.let { " · $it" } ?: ""), Modifier.weight(1f),
                    style = TextStyle(fontSize = AppFonts.body, color = if (i == 0) AppColors.brand else AppColors.textPrimary, fontWeight = if (i == 0) FontWeight.Medium else FontWeight.Normal),
                )
                if (i == 0) HintText("栈顶")
            }
        }
    }
}

@Composable
private fun LinkItem(title: String, url: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().throttleClick(onClick = onClick).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = TextStyle(fontSize = AppFonts.body, color = AppColors.textPrimary))
            HintText(url, maxLines = 1)
        }
        AppIcon(AppIcons.ARROW_RIGHT, size = AppDimens.iconS, tint = AppColors.textSecondary)
    }
}

@Composable
private fun ButtonRow(vararg buttons: Pair<String, () -> Unit>) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        buttons.forEach { (label, onClick) -> AppButton(label, Modifier.weight(1f), variant = ButtonVariant.Secondary, onClick = onClick) }
    }
}
