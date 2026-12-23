package com.carai.app.ui.toolbox.catalog

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.carai.app.uikit.components.ActionSheet
import com.carai.app.uikit.components.AppBottomSheet
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.AppDialog
import com.carai.app.uikit.components.AppImage
import com.carai.app.uikit.components.AppMenu
import com.carai.app.uikit.components.AppPopover
import com.carai.app.uikit.components.AppTooltip
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.ContentCover
import com.carai.app.uikit.components.CoverTransition
import com.carai.app.uikit.components.DialogAction
import com.carai.app.uikit.components.DialogActionStyle
import com.carai.app.uikit.components.ListItem
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.MenuItem
import com.carai.app.uikit.components.PromptSpec
import com.carai.app.uikit.components.SheetAction
import com.carai.app.uikit.components.SheetTextButton
import com.carai.app.uikit.components.overlay.overlayAnchor
import com.carai.app.uikit.components.overlay.rememberOverlayAnchor
import com.carai.app.uikit.icons.AppIcon
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.throttleClick
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Composable
private fun DemoText(text: String) = Text(text, style = TextStyle(fontSize = AppFonts.body, lineHeight = AppFonts.body * 1.5f, color = AppColors.textBody))

internal val dialogDemo = ComponentDemo(
    "dialog", "弹窗", "AppDialog", AppIcons.WARNING, "确认、输入、图文与自定义内容。宽度固定，进出场都有动画。",
    """
    if (overlay.confirm("退出登录？", "退出后将收不到车辆通知")) logout()
    val name = overlay.prompt("修改昵称", initial = "小艾") ?: return

    AppDialog(show, onDismiss = { show = false }, title = "发现新版本", actions = listOf(
        DialogAction("以后再说") { show = false },
        DialogAction("立即更新", DialogActionStyle.PRIMARY) { update() },
    ))
    """.trimIndent(),
) {
    val overlay = LocalOverlay.current
    val scope = rememberCoroutineScope()
    var image by remember { mutableStateOf(false) }
    var stacked by remember { mutableStateOf(false) }
    var custom by remember { mutableStateOf(false) }
    DemoSection("挂起函数，直接拿结果") {
        DemoButtons(
            "确认" to { scope.launch { overlay.toast(if (overlay.confirm("退出登录？", "退出后将收不到车辆通知")) "已退出" else "已取消") }; Unit },
            "危险操作" to { scope.launch { if (overlay.confirm("解绑车辆", "解绑后需要重新验证车主身份才能控车，确定继续吗？", "解绑", destructive = true)) overlay.toastSuccess("已解绑") }; Unit },
            "单按钮" to { scope.launch { overlay.confirm("操作完成", confirmText = "知道了", cancelText = null) }; Unit },
            "长文案" to { scope.launch { overlay.confirm("更新说明", List(14) { "${it + 1}. 优化空调预约与座椅加热的联动逻辑，修复已知问题" }.joinToString("\n"), "更新") }; Unit },
            "输入框" to { scope.launch { overlay.prompt(PromptSpec("修改昵称", "2 到 12 个字", "小艾", "请输入昵称", 12) { if (it.length < 2) "至少 2 个字" else null })?.let { overlay.toastSuccess("你好，$it") } }; Unit },
            "连续两个" to { scope.launch { if (overlay.confirm("第一步", "点确定继续")) overlay.confirm("第二步", "后一个会等前一个关闭再出现") }; Unit },
        )
    }
    DemoSection("组件形式，内容自由组合") {
        DemoButtons("带图片" to { image = true }, "按钮上下排列" to { stacked = true }, "自定义内容" to { custom = true })
    }
    AppDialog(
        image, { image = false }, title = "全新座舱主题", message = "晨曦、深海、极光三款主题已上线",
        image = { AppImage("https://example.com/theme.jpg", Modifier.fillMaxWidth().height(150.dp)) },
        actions = listOf(DialogAction("以后再说") { image = false }, DialogAction("去看看", DialogActionStyle.PRIMARY) { image = false; overlay.toast("打开主题") }),
    )
    AppDialog(
        stacked, { stacked = false }, title = "开启车辆通知", message = "及时了解充电、告警与远程控车结果",
        actions = listOf(DialogAction("不再提醒") { stacked = false }, DialogAction("稍后") { stacked = false }, DialogAction("立即开启", DialogActionStyle.PRIMARY) { stacked = false }),
    )
    AppDialog(custom, { custom = false }, title = "本次行程", actions = listOf(DialogAction("完成", DialogActionStyle.PRIMARY) { custom = false })) {
        Row(Modifier.fillMaxWidth().padding(vertical = AppDimens.space2), horizontalArrangement = Arrangement.SpaceEvenly) {
            listOf("32.6 公里" to "里程", "48 分钟" to "用时", "14.2 度" to "能耗").forEach { (value, label) ->
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(value, style = TextStyle(fontSize = AppFonts.subtitle, color = AppColors.textPrimary))
                    Text(label, style = TextStyle(fontSize = AppFonts.caption, color = AppColors.textSecondary))
                }
            }
        }
    }
}

internal val sheetDemo = ComponentDemo(
    "bottom_sheet", "底部面板", "AppBottomSheet", AppIcons.LAYERS, "半模态面板：滑入滑出，下拉、点遮罩、返回键都能关闭，自动避让安全区与键盘。",
    """
    AppBottomSheet(show, onDismiss = { show = false }, title = "筛选",
        leading = { SheetTextButton("重置") { reset() } },
        trailing = { SheetTextButton("确定", primary = true) { apply() } },
    ) { … }
    """.trimIndent(),
) {
    val overlay = LocalOverlay.current
    var basic by remember { mutableStateOf(false) }
    var actions by remember { mutableStateOf(false) }
    var list by remember { mutableStateOf(false) }
    var plain by remember { mutableStateOf(false) }
    DemoSection("变体") {
        DemoButtons("标题 + 内容" to { basic = true }, "左右操作" to { actions = true }, "长列表" to { list = true }, "无标题" to { plain = true })
    }
    AppBottomSheet(basic, { basic = false }, title = "充电说明") {
        Column(Modifier.padding(horizontal = AppDimens.pagePadding).padding(top = AppDimens.space1, bottom = AppDimens.space4), verticalArrangement = Arrangement.spacedBy(AppDimens.space4)) {
            DemoText("日常通勤建议充至 80%，长途出行前可充满。电量低于 20% 时请尽快补能，有助于延长电池寿命。")
            AppButton("在面板上弹 toast", Modifier.fillMaxWidth()) { overlay.toastSuccess("toast 在面板上方") }
        }
    }
    AppBottomSheet(
        actions, { actions = false }, title = "编辑资料",
        leading = { SheetTextButton("取消") { actions = false } },
        trailing = { SheetTextButton("确定", primary = true) { actions = false; overlay.toastSuccess("已保存") } },
    ) {
        Column(Modifier.padding(horizontal = AppDimens.pagePadding)) { listOf("头像", "昵称", "所在城市").forEach { ListItem(it, "去修改") { } } }
    }
    AppBottomSheet(list, { list = false }, title = "选择车型") {
        LazyColumn(Modifier.fillMaxWidth().padding(horizontal = AppDimens.pagePadding)) { items(30) { i -> ListItem("车型 ${i + 1}") { list = false; overlay.toast("车型 ${i + 1}") } } }
    }
    AppBottomSheet(plain, { plain = false }) { Box(Modifier.padding(AppDimens.pagePadding)) { DemoText("没有标题时只保留拖拽条。") } }
}

internal val actionSheetDemo = ComponentDemo(
    "action_sheet", "操作菜单", "ActionSheet", AppIcons.MENU, "从底部弹出的一组操作，支持图标、描述、选中与危险项。",
    """
    when (overlay.actionSheet(listOf(SheetAction("拍照"), SheetAction("从相册选择")))) {
        0 -> takePhoto()
        1 -> pickImage()
    }
    """.trimIndent(),
) {
    val overlay = LocalOverlay.current
    val scope = rememberCoroutineScope()
    var show by remember { mutableStateOf(false) }
    fun pick(actions: List<SheetAction>, title: String? = null) {
        scope.launch { overlay.actionSheet(actions, title)?.let { overlay.toast(actions[it].title) } ?: overlay.toast("已取消") }
    }
    DemoSection("挂起函数") {
        DemoButtons(
            "基础" to { pick(listOf(SheetAction("拍照"), SheetAction("从相册选择"))) },
            "标题 + 危险项" to { pick(listOf(SheetAction("分享"), SheetAction("编辑", enabled = false), SheetAction("删除", destructive = true)), "帖子操作") },
            "图标 + 描述" to {
                pick(listOf(
                    SheetAction("极速补能", icon = AppIcons.CHARGE, description = "优先选择超充站", selected = true),
                    SheetAction("经济优先", icon = AppIcons.WALLET, description = "选择价格更低的充电站"),
                    SheetAction("家充预约", icon = AppIcons.HOME, description = "未绑定家用充电桩", enabled = false),
                ), "补能偏好")
            },
            "很多项" to { pick(List(20) { SheetAction("选项 ${it + 1}") }, "超过 8 项时可滚动") },
        )
    }
    DemoSection("组件形式") { DemoButtons("自己控制显隐" to { show = true }) }
    ActionSheet(show, listOf(SheetAction("导航到车辆", icon = AppIcons.NAVIGATE), SheetAction("鸣笛闪灯", icon = AppIcons.HORN)), { show = false })
}

internal val popoverDemo = ComponentDemo(
    "popover", "气泡提示", "AppPopover / AppTooltip", AppIcons.COMMENT, "锚定在组件旁、带箭头，自动选择上下方向，不会超出屏幕。",
    """
    val anchor = rememberOverlayAnchor()
    AppIcon(AppIcons.QUESTION, Modifier.overlayAnchor(anchor).throttleClick { show = true })
    AppTooltip(show, anchor, "按 CLTC 工况估算", onDismiss = { show = false })
    """.trimIndent(),
) {
    DemoSection("文字提示（左、中、右）") {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TooltipIcon("最左边的提示会自动贴边，箭头仍然指向图标")
            TooltipIcon("短提示")
            TooltipIcon("最右边也一样，不会超出屏幕")
        }
    }
    DemoSection("自定义内容") {
        val anchor = rememberOverlayAnchor()
        var show by remember { mutableStateOf(false) }
        Box(Modifier.overlayAnchor(anchor)) { AppButton("查看胎压", variant = ButtonVariant.Secondary) { show = true } }
        AppPopover(show, anchor, { show = false }) {
            Column(verticalArrangement = Arrangement.spacedBy(AppDimens.space2)) {
                Text("胎压正常", style = TextStyle(fontSize = AppFonts.subtitle, color = AppColors.textPrimary))
                Text("左前 2.5　右前 2.5\n左后 2.6　右后 2.6", style = TextStyle(fontSize = AppFonts.caption, lineHeight = AppFonts.caption * 1.6f, color = AppColors.textSecondary))
            }
        }
    }
}

@Composable
private fun TooltipIcon(text: String) {
    val anchor = rememberOverlayAnchor()
    var show by remember { mutableStateOf(false) }
    Box(Modifier.size(AppDimens.touchTarget).overlayAnchor(anchor).throttleClick { show = true }, contentAlignment = Alignment.Center) {
        AppIcon(AppIcons.QUESTION, size = AppDimens.iconL, tint = AppColors.brand)
    }
    AppTooltip(show, anchor, text, { show = false })
}

internal val menuDemo = ComponentDemo(
    "menu", "下拉菜单", "AppMenu", AppIcons.MORE, "锚定在按钮旁的菜单，左右边缘自动对齐按钮，支持图标、选中、分组与危险项。",
    """
    val anchor = rememberOverlayAnchor()
    AppIcon(AppIcons.MORE, Modifier.overlayAnchor(anchor).throttleClick { show = true })
    AppMenu(show, anchor, listOf(MenuItem("编辑", AppIcons.EDIT), MenuItem("删除", AppIcons.DELETE, destructive = true)),
        onDismiss = { show = false }) { index -> … }
    """.trimIndent(),
) {
    val overlay = LocalOverlay.current
    var sort by remember { mutableStateOf(0) }
    val sorts = listOf("综合排序", "距离最近", "价格最低")
    DemoSection("操作菜单与单选菜单") {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            MenuButton(sorts[sort], sorts.mapIndexed { i, s -> MenuItem(s, selected = i == sort) }) { sort = it }
            val items = listOf(
                MenuItem("编辑", AppIcons.EDIT), MenuItem("分享", AppIcons.SHARE), MenuItem("置顶", AppIcons.ARROW_UP, enabled = false),
                MenuItem("删除", AppIcons.DELETE, destructive = true, divider = true),
            )
            MenuButton("更多操作", items) { overlay.toast(items[it].text) }
        }
    }
    DemoSection("项目很多时滚动") {
        val items = List(20) { MenuItem("第 ${it + 1} 项") }
        MenuButton("20 项", items) { overlay.toast(items[it].text) }
    }
}

@Composable
private fun MenuButton(text: String, items: List<MenuItem>, onSelect: (Int) -> Unit) {
    val anchor = rememberOverlayAnchor()
    var show by remember { mutableStateOf(false) }
    Box(Modifier.overlayAnchor(anchor)) { AppButton(text, variant = ButtonVariant.Secondary) { show = true } }
    AppMenu(show, anchor, items, { show = false }, onSelect = onSelect)
}

internal val coverDemo = ComponentDemo(
    "content_cover", "全屏模态", "ContentCover", AppIcons.FULLSCREEN, "盖住整个页面的临时流程，从底部升起或淡入，返回键关闭。",
    """
    ContentCover(show, onDismiss = { show = false }) {
        Column { AppTopBar("编辑", topInset, showBack = false) { SheetTextButton("关闭") { show = false } } }
    }
    """.trimIndent(),
) {
    var slide by remember { mutableStateOf(false) }
    var fade by remember { mutableStateOf(false) }
    DemoSection("转场") { DemoButtons("底部升起" to { slide = true }, "淡入放大" to { fade = true }) }
    ContentCover(slide, { slide = false }) {
        Column {
            AppTopBar("预约试驾", topInset, showBack = false) { SheetTextButton("关闭") { slide = false } }
            Box(Modifier.padding(AppDimens.pagePadding)) { DemoSection("说明") { DemoText("这是盖在页面上的临时流程，关闭后回到原来的位置。") } }
        }
    }
    ContentCover(fade, { fade = false }, CoverTransition.FADE, containerColor = Color.Black) {
        Column(Modifier.align(Alignment.Center).padding(AppDimens.space6), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(AppDimens.space5)) {
            AppIcon(AppIcons.SPARKLE, size = AppDimens.iconXL, tint = Color.White)
            Text("欢迎使用全新首页", style = TextStyle(fontSize = AppFonts.title, color = Color.White))
            AppButton("开始体验", Modifier.fillMaxWidth()) { fade = false }
        }
    }
}
