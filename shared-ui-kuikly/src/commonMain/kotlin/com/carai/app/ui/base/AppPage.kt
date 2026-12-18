package com.carai.app.ui.base

import com.carai.app.domain.App
import com.carai.app.domain.AppConfig
import com.carai.app.domain.AppGraph
import com.carai.app.domain.genui.agent.LlmConfig
import com.carai.app.ui.router.AppRoutes
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.page.BasePage
import com.carai.app.uikit.page.Kit
import com.tencent.kuikly.core.nvi.serialization.json.JSONObject

/**
 * 业务页面基类：在底座 [BasePage] 之上安装业务容器 [AppGraph]（App.graph），并注册路由表。
 * 业务页面一律继承它，通过 [graph] 取 Repository / UseCase / 全局状态；底座能力用 `graph.core` 或 `Kit.core`。
 */
abstract class AppPage : BasePage() {
    protected val graph: AppGraph get() = App.graph

    override fun onSetup() {
        if (!App.isInstalled) {
            App.install(AppGraph(Kit.core, appConfigFrom(params)))
            AppRoutes.register(Kit.core.router)
        }
    }

    override fun onReady() {
        graph.onAppStart(loginPage = Pages.LOGIN)
    }

    private fun appConfigFrom(p: JSONObject): AppConfig {
        val default = AppConfig()
        return AppConfig(
            apiBaseUrl = p.optString("apiBaseUrl"),
            useMockApi = p.optString("useMockApi").let { if (it.isBlank()) default.useMockApi else it == "true" || it == "1" },
            llm = LlmConfig(p.optString("llmBaseUrl"), p.optString("llmApiKey"), p.optString("llmModel")),
            debug = p.optString("debug").let { if (it.isBlank()) default.debug else it == "true" || it == "1" },
        )
    }
}
