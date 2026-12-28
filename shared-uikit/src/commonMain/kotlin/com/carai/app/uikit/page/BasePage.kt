package com.carai.app.uikit.page

import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.background
import com.carai.app.uikit.window.toWindowInfo
import com.carai.app.uikit.window.LocalWindowInfo
import com.carai.app.uikit.window.HostFold
import com.carai.app.uikit.theme.AppColors
import com.carai.app.core.window.WindowInfo
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import com.carai.app.core.perf.PageLoad
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import com.carai.app.core.CoreGraph
import com.carai.app.core.crash.CrashReporter
import com.carai.app.core.log.Logger
import com.carai.app.core.result.AppError
import com.carai.app.core.router.RouteParams
import com.carai.app.uikit.bridge.KuiklyPlatform
import com.carai.app.uikit.bridge.NativeModules
import com.carai.app.uikit.bridge.kuiklyPlatformServices
import com.carai.app.uikit.bridge.toDeviceInfo
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.OverlayHost
import com.carai.app.uikit.theme.AppTheme
import com.carai.app.uikit.util.LocalScreenReader
import com.carai.app.uikit.util.ReleaseWhenHidden
import com.tencent.kuikly.compose.ComposeContainer
import com.tencent.kuikly.compose.setContent
import com.tencent.kuikly.compose.ui.semantics.isTraversalGroup
import com.tencent.kuikly.compose.ui.semantics.semantics
import com.tencent.kuikly.core.module.Module
import com.tencent.kuikly.core.nvi.serialization.json.JSONObject

/** 页面窗口 + 四边安全区 */
private data class PageWindow(val info: WindowInfo, val top: Float, val bottom: Float, val left: Float, val right: Float)

/**
 * 所有 Kuikly 页面的基类（底座层，不含业务）。负责：
 * 1. 宿主没有在启动时安装底座（ui 模块的 AppRuntime.start）时，由首个页面安装 [Kit]（只支持 Kuikly 页面）
 * 2. 注册全部自定义原生 Module，把页面登记到 [KuiklyPlatform]（进程级服务取栈顶页面调原生）
 * 3. 包裹 [AppTheme]（深浅色）+ [OverlayHost]（Toast / Dialog / Loading）
 * 4. 提供 [LocalWindowInfo]：折叠 / 旋转 / 分屏时更新，页面据此切换布局
 * 5. 自动上报 page_view / page_leave 埋点（页面名取 [trackPageName]）
 *
 * 业务层再继承一层（shared-ui-kuikly 的 AppPage）安装 AppGraph，并在 [onSetup] 里做业务初始化。
 *
 * 注意：willInit 阶段 Module 还没初始化，不要在这里读写 KV / 发请求；放到 Compose 的 LaunchedEffect / 点击回调里。
 */
abstract class BasePage : ComposeContainer() {
    protected val log by lazy { Logger(this::class.simpleName ?: "Page") }
    protected val core: CoreGraph get() = Kit.core
    protected val params: JSONObject get() = pageData.params

    /** 埋点用的页面名，默认取 @Page 注册名 */
    protected open val trackPageName: String get() = pageName

    /** 窗口与安全区的快照。Kuikly 的 pageData 变化不会触发 Compose 重组，所以存成 Compose 状态 */
    private var windowState by mutableStateOf<PageWindow?>(null)
    private var hostFold: HostFold? = null
    private val pageWindow: PageWindow get() = windowState ?: readWindow().also { windowState = it }

    /** 顶部安全区（状态栏 / 刘海），单位 dp。折叠、旋转后会变，在 Composable 里直接读即可自动更新 */
    protected val topInset: Float get() = pageWindow.top
    protected val bottomInset: Float get() = pageWindow.bottom

    private var enterTime = 0L
    private lateinit var load: PageLoad

    @Composable
    protected abstract fun Content()

    /** 这个页面是系统重建的，不是用户刚打开的 */
    protected val isRestored: Boolean get() = params.optBoolean(RouteParams.RESTORED)

    /** setContent 之前调用（只做内存里的初始化，不能调原生 Module）。此时 Kit 已安装 */
    protected open fun onSetup() {}

    /** 首帧组合后调用（每个页面一次）：此时原生 Module 已可用，可以读 KV、发请求、上报埋点 */
    protected open fun onReady() {}

    /** 出错时除了「重新加载」还有什么办法，业务层覆盖。uikit 不认识登录页 */
    protected open fun recoveryOf(error: AppError): ErrorRecovery? = null

    override fun willInit() {
        super.willInit()
        KuiklyPlatform.register(this)
        if (!Kit.isInstalled) {
            Kit.install(CoreGraph(kuiklyPlatformServices(pageData.toDeviceInfo())))
        }
        if (isRestored) core.restore.recreate()
        load = PageLoad(trackPageName, core.perf, core.tracer.resume(params.optString(RouteParams.TRACE)) ?: core.tracer.start("open $trackPageName"))
        onSetup()
        setContent {
            LaunchedEffect(Unit) {
                onReady()
                // 首帧画完才算打开
                withFrameNanos { }
                load.firstFrame()
                core.perf.onFirstScreen()
                core.startup.onPageShown()
                load.interactiveAfter(::awaitSmoothFrames)
            }
            val w = pageWindow
            val reader = Kit.core.screenReader.collectAsState().value ?: pageData.isAccessibilityRunning
            AppTheme {
                CompositionLocalProvider(LocalWindowInfo provides w.info.inset(w.left, w.right), LocalPageLoad provides load, LocalErrorRecovery provides ::recoveryOf, LocalScreenReader provides reader) {
                    // 横屏刘海、iPhone Duo 的侧边状态栏：整页让开，页面不用逐个处理
                    // 语义变化时 Kuikly 才会把名称、角色发给原生：读屏中途打开时改一下这个标记，让整页重新发一遍
                    Box(Modifier.fillMaxSize().semantics { isTraversalGroup = reader }.background(AppColors.pageBg).padding(start = w.left.dp, end = w.right.dp)) {
                        OverlayHost(bottomInset) {
                            RouteRejectionToast()
                            ReleaseWhenHidden(pageVisible) { Content() }
                        }
                    }
                }
            }
        }
    }

    /** 决定要不要把名称、角色发给原生。鸿蒙的 pageData 里没有这一项；另外两端只有打开页面时的值 */
    override fun isAccessibilityRunning(): Boolean =
        (if (Kit.isInstalled) core.screenReader.value else null) ?: super.isAccessibilityRunning()

    private fun readWindow(): PageWindow {
        val s = pageData.safeAreaInsets
        // 首次创建时部分系统还没有安全区数据，用状态栏高度兜底；之后以安全区为准（iPhone Duo 展开时状态栏在侧边，顶部可以为 0）
        val top = if (s.top > 0f || s.left > 0f || s.right > 0f) s.top else pageData.statusBarHeight
        return PageWindow(pageData.toWindowInfo(hostFold), top, s.bottom, s.left, s.right)
    }

    override fun onReceivePagerEvent(pagerEvent: String, eventData: JSONObject) {
        super.onReceivePagerEvent(pagerEvent, eventData)
        when (pagerEvent) {
            HostFold.EVENT -> hostFold = HostFold.parse(eventData)
            PAGER_EVENT_ROOT_VIEW_SIZE_CHANGED -> Unit
            else -> return
        }
        windowState = readWindow()
    }

    /** 登录 / 协议 / 绑车等「前置条件页」完成后调用：继续打开原目标页，没有则返回上一页（结果为 true） */
    protected fun finishAndResume() = core.router.finishAndResume { params.optString(it) }

    /** 跳转被拦截器拒绝且带用户文案时，由当前可见页提示 */
    @Composable
    private fun RouteRejectionToast() {
        val overlay = LocalOverlay.current
        LaunchedEffect(Unit) {
            core.router.rejections.collect { r ->
                if (KuiklyPlatform.currentPager === this@BasePage) r.userMessage?.let { overlay.toast(it) }
            }
        }
    }

    /** 本页在最上层且可见。网页消息、定时器等异步来源在操作页面栈前要先判断它 */
    protected val isPageVisible: Boolean get() = pageVisible.value
    private val pageVisible = mutableStateOf(false)

    override fun pageDidAppear() {
        super.pageDidAppear()
        pageVisible.value = true
        // 返回到本页时让它重新成为栈顶，原生 Module 调用走当前可见页
        KuiklyPlatform.register(this)
        enterTime = core.clock.nowMillis()
        core.crash.breadcrumb(CrashReporter.TYPE_PAGE, trackPageName)
        core.crash.setContext("page", trackPageName)
        // 由推送 / H5 / 扫码等打开的页面带上来源
        val source = params.optString(RouteParams.SOURCE)
        core.tracker.pageView(trackPageName, if (source.isEmpty()) emptyMap() else mapOf("source" to source))
    }

    override fun pageDidDisappear() {
        super.pageDidDisappear()
        pageVisible.value = false
        load.left()
        if (enterTime > 0) core.tracker.pageLeave(trackPageName, core.clock.nowMillis() - enterTime)
    }

    override fun pageWillDestroy() {
        KuiklyPlatform.unregister(this)
        super.pageWillDestroy()
    }

    override fun createExternalModules(): Map<String, Module>? {
        val modules = HashMap<String, Module>()
        super.createExternalModules()?.let { modules.putAll(it) }
        modules.putAll(NativeModules.create())
        return modules
    }
}
