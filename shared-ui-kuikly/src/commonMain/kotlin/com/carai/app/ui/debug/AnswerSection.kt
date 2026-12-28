package com.carai.app.ui.debug

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.domain.AppGraph
import com.carai.app.domain.assistant.AssistantMessage
import com.carai.app.domain.assistant.answer.AnswerProtocol
import com.carai.app.domain.genui.CardSamples
import com.carai.app.domain.genui.dsl.DslParser
import com.carai.app.ui.assistant.AnswerBubble
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppTextArea
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.util.rememberSafeScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 调试面板的回答联调：不接大模型，看一段回答协议会显示成什么样，也能逐字播放看生成过程。点按钮只提示，不执行 */
@Composable
internal fun AnswerSection(graph: AppGraph) {
    val overlay = LocalOverlay.current
    val scope = rememberSafeScope()
    var json by remember { mutableStateOf(CardSamples.ANSWER) }
    val parser = remember { DslParser(graph.cardComponents, graph.assistant.toToolRegistry()) }
    val data = remember { CardSamples.data()!! }
    var playing by remember { mutableStateOf<Job?>(null) }
    var message by remember { mutableStateOf(AssistantMessage.Answer(0, AnswerProtocol(parser, data).finish(json), done = true)) }

    AnswerBubble(message, streaming = !message.done, suggestions = emptyList(), onSay = {}) { call, label -> overlay.toast("「$label」会调用 ${call.name} ${call.args}") }
    AppButton("逐字播放", onClick = {
        playing?.cancel()
        playing = scope.launch {
            val protocol = AnswerProtocol(parser, data)
            for (end in 0..json.length step CHUNK) { message = AssistantMessage.Answer(0, protocol.update(json.take(end)).blocks); delay(STEP_MS) }
            message = AssistantMessage.Answer(0, protocol.finish(json), done = true)
        }
    })
    AppTextArea(json, { json = it; playing?.cancel(); message = AssistantMessage.Answer(0, AnswerProtocol(parser, data).finish(it), done = true) }, "回答协议，数据用 sample.xxx 引用", maxLength = MAX_LENGTH, showCount = false)
}

private const val MAX_LENGTH = 5000
private const val CHUNK = 6
private const val STEP_MS = 30L
