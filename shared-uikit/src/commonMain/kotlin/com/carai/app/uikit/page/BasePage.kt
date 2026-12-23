package com.carai.app.uikit.page

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.carai.app.core.CoreGraph
import com.carai.app.core.crash.CrashReporter
import com.carai.app.core.log.Logger
import com.carai.app.core.router.RouteParams
import com.carai.app.uikit.bridge.KuiklyPlatform
import com.carai.app.uikit.bridge.NativeModules
import com.carai.app.uikit.bridge.kuiklyPlatformServices
import com.carai.app.uikit.bridge.toDeviceInfo
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.OverlayHost
import com.carai.app.uikit.theme.AppTheme
import com.tencent.kuikly.compose.ComposeContainer
import com.tencent.kuikly.compose.setContent
import com.tencent.kuikly.core.module.Module
import com.tencent.kuikly.core.nvi.serialization.json.JSONObject

/**
 * 所有 Kuikly 页面的基类（底座层，不含业务）。负责：
 * 1. 宿主没有在启动时安装底座（ui 模块的 AppRuntime.start）时，由首个页面安装 [Kit]（只支持 Kuikly 页面）
 * 2. 注册全部自定义原生 Module，把页面登记到 [KuiklyPlatform]（进程级服务取栈顶页面调原生）
 * 3. 包裹 [AppTheme]（深浅色）+ [OverlayHost]（Toast / Dialog / Loading）
 * 4. 自动上报 page_view / page_leave 埋点（页面名取 [trackPageName]）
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

    /** 顶部安全区（状态栏 / 刘海），单位 dp */
    protected val topInset: Float get() = maxOf(pageData.safeAreaInsets.top, pageData.statusBarHeight)
    protected val bottomInset: Float get() = pageData.safeAreaInsets.bottom

    private var enterTime = 0L

    @Composable
    protected abstract fun Content()

    /** setContent 之前调用（只做内存里的初始化，不能调原生 Module）。此时 Kit 已安装 */
    protected open fun onSetup() {}

    /** 首帧组合后调用（每个页面一次）：此时原生 Module 已可用，可以读 KV、发请求、上报埋点 */
    protected open fun onReady() {}

    override fun willInit() {
        super.willInit()
        KuiklyPlatform.register(this)
        if (!Kit.isInstalled) {
            Kit.install(CoreGraph(kuiklyPlatformServices(pageData.toDeviceInfo())))
        }
        onSetup()
        setContent {
            LaunchedEffect(Unit) { onReady() }
            AppTheme {
                OverlayHost(bottomInset) {
                    RouteRejectionToast()
                    Content()
                }
            }
        }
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
    protected var isPageVisible = false
        private set

    override fun pageDidAppear() {
        super.pageDidAppear()
        isPageVisible = true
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
        isPageVisible = false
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
