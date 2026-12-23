package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.clickable
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.layout.widthIn
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.material3.CircularProgressIndicator
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.text.style.TextAlign
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.compose.ui.window.Dialog
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay

/** 确认框参数 */
data class ConfirmSpec(
    val title: String,
    val message: String = "",
    val confirmText: String = "确定",
    val cancelText: String? = "取消",
    val destructive: Boolean = false,
    val onResult: (Boolean) -> Unit = {},
)

/** ActionSheet 的一项 */
data class SheetAction(val title: String, val destructive: Boolean = false, val enabled: Boolean = true)

internal class ActionSheetSpec(val title: String?, val actions: List<SheetAction>, val onResult: (Int?) -> Unit)

/**
 * 页面级浮层控制器：Toast / Loading / 确认框 / ActionSheet / 大图预览。BasePage 已自动提供，组件里这样取：
 * ```
 * val overlay = LocalOverlay.current
 * overlay.toast("已保存")
 * overlay.showLoading("提交中"); ...; overlay.hideLoading()
 * if (overlay.confirm("确认退出登录？")) logout()      // suspend
 * when (overlay.actionSheet(listOf(SheetAction("拍照"), SheetAction("从相册选择")))) { 0 -> ...; 1 -> ... }   // suspend，取消返回 null
 * overlay.previewImages(urls, index)
 * ```
 */
@Stable
class OverlayController {
    internal var toastText by mutableStateOf<String?>(null)
    internal var toastSeq by mutableStateOf(0)
    internal var loadingText by mutableStateOf<String?>(null)
    internal var confirmSpec by mutableStateOf<ConfirmSpec?>(null)
    internal var sheetSpec by mutableStateOf<ActionSheetSpec?>(null)
    internal var previewSpec by mutableStateOf<PreviewSpec?>(null)

    fun toast(text: String) {
        toastText = text
        toastSeq++
    }

    fun showLoading(text: String = "加载中") { loadingText = text }
    fun hideLoading() { loadingText = null }
    val isLoading: Boolean get() = loadingText != null

    fun showConfirm(spec: ConfirmSpec) { confirmSpec = spec }

    /** 挂起直到用户选择，确定返回 true */
    suspend fun confirm(
        title: String,
        message: String = "",
        confirmText: String = "确定",
        cancelText: String? = "取消",
        destructive: Boolean = false,
    ): Boolean {
        val result = CompletableDeferred<Boolean>()
        showConfirm(ConfirmSpec(title, message, confirmText, cancelText, destructive) { result.complete(it) })
        return result.await()
    }

    /** 底部操作菜单，挂起直到选择；返回选中的下标，取消返回 null */
    suspend fun actionSheet(actions: List<SheetAction>, title: String? = null): Int? {
        val result = CompletableDeferred<Int?>()
        sheetSpec = ActionSheetSpec(title, actions) { result.complete(it) }
        return result.await()
    }

    /** 全屏大图预览 */
    fun previewImages(urls: List<String>, index: Int = 0) {
        if (urls.isNotEmpty()) previewSpec = PreviewSpec(urls, index)
    }

    /** 包裹一段耗时操作，自动显示 / 隐藏 Loading */
    suspend fun <T> withLoading(text: String = "加载中", block: suspend () -> T): T {
        showLoading(text)
        try { return block() } finally { hideLoading() }
    }
}

val LocalOverlay = staticCompositionLocalOf<OverlayController> { error("OverlayHost 未提供（页面需继承 BasePage）") }

/** 浮层宿主：内容在下，Toast / Loading / Dialog 盖在上面 */
@Composable
fun OverlayHost(bottomInset: Float = 0f, content: @Composable () -> Unit) {
    val controller = remember { OverlayController() }
    CompositionLocalProvider(LocalOverlay provides controller) {
        Box(Modifier.fillMaxSize()) {
            content()
            controller.loadingText?.let { LoadingMask(it) }
            controller.toastText?.let { text ->
                LaunchedEffect(controller.toastSeq) {
                    delay(2000)
                    controller.toastText = null
                }
                Box(Modifier.fillMaxSize().padding(bottom = (bottomInset + 96).dp), contentAlignment = Alignment.BottomCenter) {
                    Text(
                        text,
                        modifier = Modifier.widthIn(max = 280.dp).clip(RoundedCornerShape(AppDimens.radiusSmall))
                            .background(Color(0xE6202228)).padding(horizontal = 16.dp, vertical = 10.dp),
                        style = TextStyle(fontSize = AppFonts.caption, color = Color.White, textAlign = TextAlign.Center),
                    )
                }
            }
            controller.sheetSpec?.let { spec ->
                ActionSheet(spec.title, spec.actions, bottomInset) { index ->
                    controller.sheetSpec = null
                    spec.onResult(index)
                }
            }
            controller.previewSpec?.let { spec ->
                ImagePreview(spec.urls, spec.index) { controller.previewSpec = null }
            }
            controller.confirmSpec?.let { spec ->
                ConfirmDialog(spec) { ok ->
                    controller.confirmSpec = null
                    spec.onResult(ok)
                }
            }
        }
    }
}

@Composable
private fun LoadingMask(text: String) {
    // 拦截点击，防止 Loading 时误操作
    Box(Modifier.fillMaxSize().background(Color(0x22000000)).clickable { }, contentAlignment = Alignment.Center) {
        Column(
            Modifier.clip(RoundedCornerShape(AppDimens.radiusBlock)).background(Color(0xE6202228)).padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            CircularProgressIndicator(Modifier.size(28.dp), color = Color.White, strokeWidth = 2.5.dp)
            Text(text, style = TextStyle(fontSize = AppFonts.caption, color = Color.White))
        }
    }
}

/** 确认对话框（也可单独使用） */
@Composable
fun ConfirmDialog(spec: ConfirmSpec, onResult: (Boolean) -> Unit) {
    Dialog(onDismissRequest = { onResult(false) }) {
        Column(
            Modifier.widthIn(max = 300.dp).clip(RoundedCornerShape(AppDimens.radiusCard)).background(AppColors.cardBg).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(spec.title, style = TextStyle(fontSize = AppFonts.subtitle, color = AppColors.textPrimary, fontWeight = FontWeight.Bold))
            if (spec.message.isNotEmpty()) {
                Text(spec.message, style = TextStyle(fontSize = AppFonts.body, color = AppColors.textBody))
            }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                spec.cancelText?.let {
                    AppButton(it, Modifier.weight(1f), variant = ButtonVariant.Secondary) { onResult(false) }
                }
                AppButton(spec.confirmText, Modifier.weight(1f), variant = if (spec.destructive) ButtonVariant.Danger else ButtonVariant.Primary) { onResult(true) }
            }
        }
    }
}

/** 底部操作菜单（也可单独使用）：选择回调下标，取消回调 null */
@Composable
fun ActionSheet(title: String?, actions: List<SheetAction>, bottomInset: Float = 0f, onResult: (Int?) -> Unit) {
    com.tencent.kuikly.compose.material3.ModalBottomSheet(
        visible = true,
        onDismissRequest = { onResult(null) },
        containerColor = AppColors.pageBg,
    ) {
        Column(Modifier.fillMaxWidth().padding(bottom = bottomInset.dp)) {
            Column(Modifier.fillMaxWidth().background(AppColors.cardBg)) {
                if (title != null) {
                    Box(Modifier.fillMaxWidth().padding(vertical = 14.dp), contentAlignment = Alignment.Center) {
                        Text(title, style = TextStyle(fontSize = AppFonts.caption, color = AppColors.textSecondary))
                    }
                    AppDivider()
                }
                actions.forEachIndexed { i, action ->
                    if (i > 0) AppDivider()
                    Box(
                        Modifier.fillMaxWidth().clickable(enabled = action.enabled) { onResult(i) }.padding(vertical = 15.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        val color = when {
                            !action.enabled -> AppColors.disabled
                            action.destructive -> AppColors.danger
                            else -> AppColors.textPrimary
                        }
                        Text(action.title, style = TextStyle(fontSize = AppFonts.subtitle, color = color))
                    }
                }
            }
            Box(
                Modifier.fillMaxWidth().padding(top = 8.dp).background(AppColors.cardBg).clickable { onResult(null) }.padding(vertical = 15.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("取消", style = TextStyle(fontSize = AppFonts.subtitle, color = AppColors.textPrimary))
            }
        }
    }
}
