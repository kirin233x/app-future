package com.carai.demo.pages

import com.carai.demo.chat.ChatController
import com.carai.demo.platform.KuiklyLlmTransport
import com.carai.demo.platform.installKuiklyLog
import com.carai.demo.platform.kuiklyScheduler
import com.carai.demo.ui.DemoScreen
import com.carai.genui.agent.LlmConfig
import com.tencent.kuikly.compose.ComposeContainer
import com.tencent.kuikly.compose.setContent
import com.tencent.kuikly.core.annotations.Page

/**
 * AI 入口 Demo 页。大模型配置由宿主通过 pageData 传入（Android 从 local.properties → BuildConfig）。
 */
@Page("genui")
internal class GenUiPage : ComposeContainer() {
    override fun willInit() {
        super.willInit()
        installKuiklyLog()
        val params = pageData.params
        val config = LlmConfig(
            baseUrl = params.optString("llmBaseUrl"),
            apiKey = params.optString("llmApiKey"),
            model = params.optString("llmModel"),
        )
        val controller = ChatController(config, KuiklyLlmTransport(this), kuiklyScheduler(this))
        // 调试/截图用：宿主可通过 pageData 预设车况和问题，如 presetScenario=TIRE_LOW, presetQuestions="问题1|问题2"
        controller.applyPreset(params.optString("presetScenario"), params.optString("presetQuestions"))
        val insets = pageData.safeAreaInsets
        val topInset = maxOf(insets.top, pageData.statusBarHeight)
        val bottomInset = insets.bottom
        setContent {
            DemoScreen(controller, topInset, bottomInset)
        }
    }
}
