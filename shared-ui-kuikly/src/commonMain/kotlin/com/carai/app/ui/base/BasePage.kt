package com.carai.app.ui.base

import androidx.compose.runtime.Composable
import com.carai.app.core.CoreGraph
import com.carai.app.core.log.Logger
import com.carai.app.domain.App
import com.carai.app.domain.AppConfig
import com.carai.app.domain.AppGraph
import com.carai.app.domain.genui.agent.LlmConfig
import com.carai.app.ui.platform.KuiklyPlatform
import com.carai.app.ui.platform.KuiklyPlatformServices
import com.carai.app.ui.platform.KvModule
import com.carai.app.ui.platform.toDeviceInfo
import com.tencent.kuikly.compose.ComposeContainer
import com.tencent.kuikly.compose.setContent
import com.tencent.kuikly.core.module.Module
import com.tencent.kuikly.core.nvi.serialization.json.JSONObject

/**
 * 所有 Kuikly 页面的基类。负责：
 * 1. 首个页面创建时初始化 [AppGraph]（配置来自宿主传入的 pageData）
 * 2. 注册自定义 Module（KV 等），把页面登记到 [KuiklyPlatform]
 * 3. 提供安全区 inset，子类只需实现 [Content]
 *
 * 注意：willInit 阶段 Module 尚未初始化，不要在 willInit 里读写 KV / 发请求；
 * 放到 Compose 里（LaunchedEffect / 点击事件）做。
 */
abstract class BasePage : ComposeContainer() {
    protected val log by lazy { Logger(this::class.simpleName ?: "Page") }
    protected val graph: AppGraph get() = App.graph
    protected val params: JSONObject get() = pageData.params

    /** 顶部安全区（状态栏 / 刘海），单位 dp */
    protected val topInset: Float get() = maxOf(pageData.safeAreaInsets.top, pageData.statusBarHeight)
    protected val bottomInset: Float get() = pageData.safeAreaInsets.bottom

    @Composable
    protected abstract fun Content()

    override fun willInit() {
        super.willInit()
        KuiklyPlatform.register(this)
        if (!App.isInstalled) {
            App.install(AppGraph(CoreGraph(KuiklyPlatformServices(pageData.toDeviceInfo())), appConfigFrom(params)))
        }
        setContent { Content() }
    }

    override fun pageDidAppear() {
        super.pageDidAppear()
        // 返回到本页时让它重新成为栈顶，原生 Module 调用走当前可见页
        KuiklyPlatform.register(this)
    }

    override fun pageWillDestroy() {
        KuiklyPlatform.unregister(this)
        super.pageWillDestroy()
    }

    override fun createExternalModules(): Map<String, Module>? {
        val modules = HashMap<String, Module>()
        super.createExternalModules()?.let { modules.putAll(it) }
        modules[KvModule.MODULE_NAME] = KvModule()
        return modules
    }

    private fun appConfigFrom(p: JSONObject): AppConfig {
        val default = AppConfig()
        return AppConfig(
            apiBaseUrl = p.optString("apiBaseUrl").ifBlank { default.apiBaseUrl },
            useMockApi = p.optString("useMockApi").let { if (it.isBlank()) default.useMockApi else it == "true" || it == "1" },
            llm = LlmConfig(p.optString("llmBaseUrl"), p.optString("llmApiKey"), p.optString("llmModel")),
            debug = p.optString("debug").let { if (it.isBlank()) default.debug else it == "true" || it == "1" },
        )
    }
}
