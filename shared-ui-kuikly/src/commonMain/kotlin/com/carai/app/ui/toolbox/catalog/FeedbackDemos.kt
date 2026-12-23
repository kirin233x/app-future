package com.carai.app.ui.toolbox.catalog

import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.AppSpinner
import com.carai.app.uikit.components.ImageGrid
import com.carai.app.uikit.components.LoadingView
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.ToastPosition
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 反馈与浮层 */
internal val feedbackDemos = DemoGroup("反馈与浮层", listOf(
    ComponentDemo(
        "toast", "轻提示", "Toast", AppIcons.MESSAGE, "屏幕居中显示，不挡操作；弹窗、底部面板打开时也在最上层。",
        """
        val overlay = LocalOverlay.current
        overlay.toast("已复制")
        overlay.toastSuccess("已保存")
        overlay.toastError(error.userMessage)
        """.trimIndent(),
    ) { ToastDemo() },
    ComponentDemo(
        "loading", "加载", "Loading", AppIcons.LOADING, "遮罩加载卡片：200 毫秒内结束不出现，避免一闪而过；可用成功 / 失败收尾。",
        """
        overlay.withLoading("提交中") { repo.submit() }

        overlay.showLoading("正在解锁")
        overlay.finishLoading("已解锁")            // 变成对勾后自动消失
        overlay.finishLoading("解锁失败", success = false)
        """.trimIndent(),
    ) { LoadingDemo() },
    dialogDemo, sheetDemo, actionSheetDemo, popoverDemo, menuDemo, coverDemo,
    ComponentDemo(
        "snackbar", "底部提示条", "Snackbar", AppIcons.UNDO, "带一个操作的提示，到时自动消失，不挡页面。",
        """
        if (overlay.snackbar("已移到回收站", "撤销")) restore()   // 挂起
        overlay.showSnackbar("已下载", "查看") { open() }
        """.trimIndent(),
    ) { SnackbarDemo() },
    ComponentDemo(
        "notice", "通知横幅", "Notice", AppIcons.BELL, "从顶部滑入的应用内通知，可点击、上滑收起。",
        """overlay.showNotice("充电完成", "已充至 90%", AppIcons.CHARGE) { openCharging() }""",
    ) { TopNoticeDemo() },
    ComponentDemo(
        "image_preview", "大图预览", "ImagePreview", AppIcons.IMAGE, "淡入放大进入，左右滑动，点击或返回键关闭。",
        "overlay.previewImages(urls, index)",
    ) {
        val overlay = LocalOverlay.current
        val urls = listOf("https://example.com/1.jpg", "https://example.com/2.jpg", "https://example.com/3.jpg")
        DemoSection("点图片打开") { ImageGrid(urls) { overlay.previewImages(urls, it) } }
    },
    skeletonDemo, exceptionDemo,
))

/** 两列等宽按钮，演示里触发浮层用 */
@Composable
internal fun DemoButtons(vararg buttons: Pair<String, () -> Unit>) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
        buttons.toList().chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
                row.forEach { (text, onClick) -> AppButton(text, Modifier.weight(1f), variant = ButtonVariant.Secondary, onClick = onClick) }
                if (row.size == 1) Box(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ToastDemo() {
    val overlay = LocalOverlay.current
    val scope = rememberCoroutineScope()
    DemoSection("样式") {
        DemoButtons(
            "文字" to { overlay.toast("已复制") },
            "成功" to { overlay.toastSuccess("保存成功") },
            "失败" to { overlay.toastError("提交失败，请稍后重试") },
            "警告" to { overlay.toastWarning("车门未关好") },
            "加载" to { overlay.toastLoading("正在同步") },
            "关闭" to { overlay.dismissToast() },
        )
    }
    DemoSection("长文字与连续弹出") {
        DemoButtons(
            "多行文字" to { overlay.toast("车辆当前处于行驶状态，为了您的安全，请停稳车辆并挂入 P 挡后再打开后备箱") },
            "图标 + 多行" to { overlay.toastWarning("动力电池电量低于 20%，建议尽快前往附近的充电站补能") },
            "连续弹出" to { scope.launch { listOf("第一条", "第二条稍微长一点", "第三条").forEach { overlay.toast(it); delay(700) } }; Unit },
            "先加载后成功" to { scope.launch { overlay.toastLoading("正在同步"); delay(1200); overlay.toastSuccess("同步完成") }; Unit },
        )
    }
    DemoSection("位置") {
        DemoButtons(
            "顶部" to { overlay.toast("顶部提示", position = ToastPosition.TOP) },
            "底部" to { overlay.toast("底部提示", position = ToastPosition.BOTTOM) },
        )
    }
}

@Composable
private fun LoadingDemo() {
    val overlay = LocalOverlay.current
    val scope = rememberCoroutineScope()
    fun run(millis: Long, end: () -> Unit) { scope.launch { overlay.showLoading("正在解锁"); delay(millis); end() } }
    DemoSection("遮罩加载") {
        DemoButtons(
            "2 秒" to { run(2000) { overlay.hideLoading() } },
            "0.1 秒（不出现）" to { run(100) { overlay.hideLoading() } },
            "成功收尾" to { run(1200) { overlay.finishLoading("已解锁") } },
            "失败收尾" to { run(1200) { overlay.finishLoading("解锁失败，请靠近车辆", success = false) } },
        )
    }
    DemoSection("区块加载") { LoadingView(text = "正在获取车况") }
    DemoSection("转圈尺寸") {
        Row(horizontalArrangement = Arrangement.spacedBy(AppDimens.space5), verticalAlignment = Alignment.CenterVertically) {
            AppSpinner(size = AppDimens.iconS)
            AppSpinner(size = AppDimens.iconL)
            AppSpinner(size = 36.dp, color = AppColors.success)
            AppSpinner(size = AppDimens.iconXL, color = AppColors.textSecondary)
        }
    }
}

@Composable
private fun SnackbarDemo() {
    val overlay = LocalOverlay.current
    val scope = rememberCoroutineScope()
    DemoSection("基础用法") {
        DemoButtons(
            "纯文字" to { overlay.showSnackbar("已加入离线下载") },
            "带操作" to { scope.launch { if (overlay.snackbar("帖子已移到回收站", "撤销")) overlay.toastSuccess("已恢复") }; Unit },
            "带图标" to { overlay.showSnackbar("行程报告已生成", "查看", AppIcons.FILE) { overlay.toast("打开报告") } },
            "长文字" to { overlay.showSnackbar("当前网络较慢，图片将在连接 Wi-Fi 后继续上传，你可以先去做别的事", "立即上传") },
            "让开底部栏" to { overlay.showSnackbar("在 TabBar 上方显示", bottomOffset = AppDimens.tabBarHeight) },
        )
    }
}

@Composable
private fun TopNoticeDemo() {
    val overlay = LocalOverlay.current
    DemoSection("基础用法") {
        DemoButtons(
            "充电完成" to { overlay.showNotice("充电完成", "已充至 90%，续航约 520 公里", AppIcons.CHARGE) { overlay.toast("打开充电详情") } },
            "只有标题" to { overlay.showNotice("你收到一条新评论", icon = AppIcons.COMMENT) },
        )
    }
}
