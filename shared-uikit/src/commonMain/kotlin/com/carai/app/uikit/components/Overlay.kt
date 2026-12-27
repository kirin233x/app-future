package com.carai.app.uikit.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.carai.app.core.i18n.i18n
import com.carai.app.core.overlay.PromptRule
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.uikit.components.overlay.KeyboardAvoidingPage
import com.carai.app.uikit.components.overlay.KeyboardState
import com.carai.app.uikit.components.overlay.LocalKeyboardState
import com.carai.app.uikit.components.overlay.LocalOverlayStack
import com.carai.app.uikit.components.overlay.OverlayRequest
import com.carai.app.uikit.components.overlay.OverlayRequests
import com.carai.app.uikit.components.overlay.OverlayStack
import com.carai.app.uikit.components.overlay.OverlayStackContent
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.icons.IconData
import com.carai.app.uikit.page.Kit
import com.carai.app.uikit.util.hiddenFromReader
import com.carai.app.uikit.util.rememberPageVisible
import com.carai.app.uikit.util.rememberSafeScope
import com.carai.app.uikit.util.saveImageToAlbum
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.platform.LocalConfiguration
import com.tencent.kuikly.compose.ui.unit.Dp
import com.tencent.kuikly.compose.ui.unit.dp
import kotlin.coroutines.resume
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * 页面级浮层控制器。BasePage 已自动提供，组件里这样取：
 * ```
 * val overlay = LocalOverlay.current
 * overlay.toast("已复制")；overlay.toastSuccess("已保存")；overlay.showError(error)
 * overlay.withLoading("提交中") { … }
 * if (overlay.confirm("确认退出登录？")) logout()
 * val name = overlay.prompt("修改昵称", initial = old) ?: return
 * when (overlay.actionSheet(listOf(SheetAction("拍照"), SheetAction("从相册选择")))) { 0 -> …; 1 -> … }
 * if (overlay.snackbar("已删除", "撤销")) restore()
 * ```
 * confirm / prompt / actionSheet / snackbar 是挂起函数，一定会返回：取消、被顶替、页面销毁时返回 false / null。
 */
@Stable
class OverlayController {
    internal val requests = OverlayRequests()
    internal var toastSpec by mutableStateOf<ToastSpec?>(null)
    internal var snackbarSpec by mutableStateOf<SnackbarSpec?>(null)
    internal var noticeSpec by mutableStateOf<NoticeSpec?>(null)
    internal var previewSpec by mutableStateOf<PreviewSpec?>(null)

    private var manualLoading by mutableStateOf<String?>(null)
    private var loadingResult by mutableStateOf<LoadingSpec?>(null)
    private val scopedLoadings = mutableStateListOf<ScopedLoading>()
    private var closed = false

    // ---- Toast ----

    /** 轻提示。重复调用时平滑替换文字，不排队；默认按字数决定停留时间 */
    fun toast(text: String, type: ToastType = ToastType.TEXT, position: ToastPosition = ToastPosition.CENTER, durationMillis: Long = toastDuration(text)) {
        if (text.isNotBlank()) toastSpec = ToastSpec(text, type, position, durationMillis)
    }

    fun toastSuccess(text: String) = toast(text, ToastType.SUCCESS)
    fun toastError(text: String) = toast(text, ToastType.ERROR)
    fun toastWarning(text: String) = toast(text, ToastType.WARNING)

    /**
     * 操作失败时的默认处理，`.onFailure { overlay.showError(it) }`：用户自己取消的不提示；权限被永久拒绝的引导去系统设置；
     * 其余提示原因，正在显示同一句时不再弹。页面有更好的说法时自己写 `onFailure`，不用经过它。
     */
    fun showError(error: AppError) {
        if (error is AppError.Cancelled) return
        val text = error.userMessage
        if (error is AppError.PermissionDenied && error.permanent) {
            showConfirm(ConfirmSpec(i18n("ui_no_permission"), text, i18n("common_open_settings")) { if (it) Kit.core.system.openAppSettings() })
        } else if (toastSpec?.text != text) toast(text)
    }

    /** 不挡操作的加载提示，直到下一个 toast 或 [dismissToast] */
    fun toastLoading(text: String) = toast(text, ToastType.LOADING)
    fun dismissToast() { toastSpec = null }

    // ---- Loading ----

    internal val loadingSpec: LoadingSpec?
        get() = scopedLoadings.lastOrNull()?.let { LoadingSpec(it.text) } ?: manualLoading?.let { LoadingSpec(it) } ?: loadingResult

    val isLoading: Boolean get() = manualLoading != null || scopedLoadings.isNotEmpty()

    /** 遮罩 Loading，期间拦截操作。能用 [withLoading] 就用它，不会漏关 */
    fun showLoading(text: String = i18n("ui_loading")) {
        loadingResult = null
        manualLoading = text
    }

    fun hideLoading() { manualLoading = null }

    /** 以成功 / 失败收尾：卡片原地变成对勾 / 叉，随后自动消失 */
    fun finishLoading(text: String, success: Boolean = true) {
        manualLoading = null
        loadingResult = LoadingSpec(text, if (success) ToastType.SUCCESS else ToastType.ERROR)
    }

    internal fun clearLoadingResult() { loadingResult = null }

    /** 包裹一段耗时操作，自动显示 / 隐藏 Loading；可以并发，全部结束才消失 */
    suspend fun <T> withLoading(text: String = i18n("ui_loading"), block: suspend () -> T): T {
        val token = ScopedLoading(text)
        loadingResult = null
        scopedLoadings.add(token)
        try { return block() } finally { scopedLoadings.remove(token) }
    }

    private class ScopedLoading(val text: String)

    // ---- 弹窗 / 菜单 ----

    fun showConfirm(spec: ConfirmSpec) = requests.add(
        OverlayRequest(false, spec.onResult, ui = { r, visible, onHidden -> ConfirmRequestDialog(spec, visible, r::answer, onHidden) }),
    )

    /** 确认框，挂起直到用户选择，确定返回 true。App 主动弹的（不是用户操作引出来的）要传 [rule]，见 [PromptRule] */
    suspend fun confirm(
        title: String,
        message: String = "",
        confirmText: String = i18n("ui_ok"),
        cancelText: String? = i18n("ui_cancel"),
        destructive: Boolean = false,
        rule: PromptRule = PromptRule(),
    ): Boolean {
        val spec = ConfirmSpec(title, message, confirmText, cancelText, destructive)
        return requests.await(false, rule) { r, visible, onHidden -> ConfirmRequestDialog(spec, visible, r::answer, onHidden) }
    }

    /** 带一个输入框的弹窗，返回输入内容，取消返回 null */
    suspend fun prompt(spec: PromptSpec): String? =
        requests.await(null) { r, visible, onHidden -> PromptRequestDialog(spec, visible, r::answer, onHidden) }

    suspend fun prompt(title: String, initial: String = "", placeholder: String = i18n("ui_enter")): String? =
        prompt(PromptSpec(title, initial = initial, placeholder = placeholder))

    /** 底部操作菜单，挂起直到选择；返回选中的下标，取消返回 null */
    suspend fun actionSheet(actions: List<SheetAction>, title: String? = null): Int? =
        requests.await(null) { r, visible, onHidden -> ActionSheet(visible, actions, r::answer, title, onHidden = onHidden) }

    // ---- 提示条 / 通知 / 预览 ----

    /** 底部提示条。[onAction] 只在用户点了按钮时调用。有 TabBar / 底部操作栏的页面用 [bottomOffset] 让开 */
    fun showSnackbar(message: String, actionText: String? = null, icon: IconData? = null, durationMillis: Long = 4000, bottomOffset: Dp = 0.dp, onAction: () -> Unit = {}) =
        replaceSnackbar(SnackbarSpec(message, actionText, icon, durationMillis, bottomOffset) { if (it) onAction() })

    /** 挂起版本：用户点了 [actionText] 返回 true，超时或被新的提示条顶替返回 false */
    suspend fun snackbar(message: String, actionText: String? = null, icon: IconData? = null, durationMillis: Long = 4000, bottomOffset: Dp = 0.dp): Boolean {
        if (closed) return false
        return suspendCancellableCoroutine { cont ->
            replaceSnackbar(SnackbarSpec(message, actionText, icon, durationMillis, bottomOffset) { if (cont.isActive) cont.resume(it) })
        }
    }

    private fun replaceSnackbar(spec: SnackbarSpec?) {
        val previous = snackbarSpec
        snackbarSpec = spec
        previous?.onResult?.invoke(false)
    }

    internal fun finishSnackbar(spec: SnackbarSpec, acted: Boolean) {
        if (snackbarSpec === spec) snackbarSpec = null
        spec.onResult(acted)
    }

    /** 顶部通知横幅（应用内消息、充电完成等） */
    fun showNotice(title: String, message: String = "", icon: IconData = AppIcons.BELL, durationMillis: Long = 4000, onClick: (() -> Unit)? = null) {
        noticeSpec = NoticeSpec(title, message, icon, durationMillis, onClick)
    }

    /** 全屏大图预览；长按可保存到相册 */
    fun previewImages(urls: List<String>, index: Int = 0) {
        if (urls.isNotEmpty()) previewSpec = PreviewSpec(urls, index)
    }

    internal fun close() {
        closed = true
        requests.close()
        replaceSnackbar(null)
    }
}

val LocalOverlay = staticCompositionLocalOf<OverlayController> { error("OverlayHost 未提供（页面需继承 BasePage）") }

/**
 * 浮层宿主，BasePage 已包好。从下到上：页面 → Snackbar → 弹窗 / 面板 / 菜单（后开的在上）→ 通知 → Loading → Toast，
 * 所以弹窗打开时 toast 也看得见。
 */
@Composable
fun OverlayHost(bottomInset: Float = 0f, content: @Composable () -> Unit) {
    val controller = remember { OverlayController() }
    val stack = remember { OverlayStack() }
    val keyboard = remember { KeyboardState() }
    val config = LocalConfiguration.current
    val topInset = maxOf(config.safeAreaInsets.top, config.statusBarHeight)
    DisposableEffect(controller) { onDispose { controller.close() } }
    val visible = rememberPageVisible()
    LaunchedEffect(visible) { controller.requests.setPageVisible(visible) }
    CompositionLocalProvider(LocalOverlay provides controller, LocalOverlayStack provides stack, LocalKeyboardState provides keyboard) {
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().hiddenFromReader(stack.covered)) { KeyboardAvoidingPage(bottomInset.dp, content) }
            controller.requests.Content()
            PreviewLayer(controller.previewSpec) { controller.previewSpec = null }
            SnackbarLayer(controller.snackbarSpec, bottomInset, controller::finishSnackbar)
            OverlayStackContent(stack)
            NoticeLayer(controller.noticeSpec, topInset) { if (controller.noticeSpec === it) controller.noticeSpec = null }
            LoadingLayer(controller.loadingSpec, controller::clearLoadingResult)
            ToastLayer(controller.toastSpec, topInset, bottomInset) { if (controller.toastSpec === it) controller.toastSpec = null }
        }
    }
}

/** 长按大图：保存到相册 */
@Composable
private fun rememberImageMenu(urls: List<String>): (Int) -> Unit {
    val overlay = LocalOverlay.current
    val scope = rememberSafeScope("image_preview")
    return { index ->
        scope.launch {
            if (overlay.actionSheet(listOf(SheetAction(i18n("ui_save_to_album")))) == null) return@launch
            when (val r = overlay.withLoading { Kit.core.saveImageToAlbum(urls[index]) }) {
                is AppResult.Success -> overlay.toastSuccess(i18n("ui_saved_to_album"))
                is AppResult.Failure -> overlay.showError(r.error)
            }
        }
    }
}

@Composable
private fun PreviewLayer(spec: PreviewSpec?, onDismiss: () -> Unit) {
    var last by remember { mutableStateOf<PreviewSpec?>(null) }
    if (spec != null) last = spec
    ContentCover(spec != null, onDismiss, CoverTransition.FADE, containerColor = Color.Black, onHidden = { last = null }) {
        last?.let { spec -> ImagePreview(spec.urls, spec.index, rememberImageMenu(spec.urls), onDismiss) }
    }
}
