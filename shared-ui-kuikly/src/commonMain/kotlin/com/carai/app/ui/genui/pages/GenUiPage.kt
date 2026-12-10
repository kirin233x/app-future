package com.carai.app.ui.genui.pages

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import com.carai.app.ui.base.BasePage
import com.carai.app.ui.genui.chat.ChatController
import com.carai.app.ui.genui.ui.DemoScreen
import com.carai.app.ui.router.Pages
import com.tencent.kuikly.core.annotations.Page

/**
 * AI 入口 Demo 页。大模型配置由宿主通过 pageData 传入（llmBaseUrl / llmApiKey / llmModel），见 AppConfig。
 * 调试 / 截图用：pageData 可带 presetScenario=TIRE_LOW、presetQuestions="问题1|问题2"。
 */
@Page(Pages.GENUI)
internal class GenUiPage : BasePage() {
    @Composable
    override fun Content() {
        val scope = rememberCoroutineScope()
        val controller = remember {
            ChatController(graph.config.llm, graph.llmClient, graph.settings, scope).also {
                it.applyPreset(params.optString("presetScenario"), params.optString("presetQuestions"))
            }
        }
        DemoScreen(controller, topInset, bottomInset)
    }
}
