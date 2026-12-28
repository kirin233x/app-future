package com.carai.app.ui.assistant

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.i18n
import com.carai.app.domain.AppBadges
import com.carai.app.domain.assistant.AssistantMessage
import com.carai.app.domain.assistant.AssistantSession
import com.carai.app.domain.assistant.answer.MessageBlock
import com.carai.app.domain.config.Flags
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppBottomSheet
import com.carai.app.uikit.components.AppIconButton
import com.carai.app.uikit.components.AppTextField
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.TopBarAction
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.util.rememberSafeScope
import com.carai.app.uikit.window.readablePadding
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.foundation.lazy.items
import com.tencent.kuikly.compose.foundation.lazy.LazyListState
import com.tencent.kuikly.compose.foundation.lazy.rememberLazyListState
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.text.input.ImeAction
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page
import kotlinx.coroutines.launch

/** 助手对话页。能做什么由 `graph.assistant` 里登记的功能决定，这里只负责展示和输入，见 docs/modules/assistant.md。参数 q 预填到输入框，要用户自己点发送（参数不可信，不能直接执行） */
@Page(Pages.ASSISTANT)
internal class AssistantPage : AppPage() {
    @Composable
    override fun Content() {
        val session = remember { graph.assistantSession() }
        val scope = rememberSafeScope("assistant")
        val messages by session.messages.collectAsState()
        val busy by session.busy.collectAsState()
        val list = rememberLazyListState()
        var showAbilities by remember { mutableStateOf(false) }
        val say: (String) -> Unit = { text -> scope.launch { session.send(text) } }

        LaunchedEffect(Unit) { session.follow() }
        LaunchedEffect(Unit) { graph.badges.opened(AppBadges.ASSISTANT) }
        // 看最后一条是谁，不看条数：「思考中」换成回复时条数不变
        LaunchedEffect(messages.lastOrNull()?.id) { if (messages.size > 1) list.animateScrollToItem(messages.size - 1) }
        // 回答边生成边变长，每长一行左右跟着滚一次。超过一屏就停在开头，让用户从头看；用户自己划开了也不拉回来
        val lines = (messages.lastOrNull() as? AssistantMessage.Answer)?.blocks?.sumOf { b -> if (b is MessageBlock.Text) b.markdown.length / CHARS_PER_LINE + 1 else 1 } ?: 0
        LaunchedEffect(lines) { if (busy && lines > 0 && list.follows(messages.size - 1)) list.scrollToItem(messages.size - 1) }

        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(
                i18n("common_assistant"), topInset,
                actions = listOf(
                    TopBarAction(i18n("assistant_what_it_can_do"), AppIcons.QUESTION) { showAbilities = true },
                    TopBarAction(i18n("assistant_clear_chat"), AppIcons.DELETE) { session.clear() },
                ),
            )
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(), state = list,
                contentPadding = readablePadding(top = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // 只有最后一条的快捷回复可以点，旧的收起来
                val last = messages.lastOrNull()?.id
                items(messages, key = { it.id }) { m -> MessageItem(m, session, latest = m.id == last, busy = busy, onSay = say) }
            }
            InputBar(busy, remember { params.optString("q").take(MAX_INPUT) }, onStop = { session.stop() }, onSend = say)
        }
        AppBottomSheet(showAbilities, { showAbilities = false }, title = i18n("assistant_abilities_title"), bottomInset = bottomInset) {
            AbilityList(remember { graph.assistant.grouped }) { showAbilities = false; say(it) }
        }
    }

    @Composable
    private fun MessageItem(m: AssistantMessage, session: AssistantSession, latest: Boolean, busy: Boolean, onSay: (String) -> Unit) {
        val scope = rememberSafeScope("assistant_item")
        val values by graph.remoteConfig.values.collectAsState()
        val rich = remember(values) { graph.remoteConfig[Flags.ASSISTANT_MARKDOWN] }
        when (m) {
            is AssistantMessage.User -> UserBubble(m.text)
            is AssistantMessage.Thinking -> ThinkingBubble(m.doing)
            is AssistantMessage.Reply, is AssistantMessage.Card, is AssistantMessage.Answer ->
                AnswerBubble(m, streaming = (m as? AssistantMessage.Answer)?.done == false, (m as? AssistantMessage.Reply)?.suggestions?.takeIf { latest }.orEmpty(), onSay, onRetry = { if (!busy) scope.launch { session.retry(m.id) } }, rich = rich) { call, label -> scope.launch { session.act(call, label) } }
            is AssistantMessage.Confirm -> ConfirmBubble(m, onConfirm = { scope.launch { session.confirm(m.id) } }, onCancel = { session.cancel(m.id) })
        }
    }

    @Composable
    private fun InputBar(busy: Boolean, initial: String, onStop: () -> Unit, onSend: (String) -> Unit) {
        var text by remember { mutableStateOf(initial) }
        fun send() {
            if (text.isBlank() || busy) return
            onSend(text)
            text = ""
        }
        Row(
            Modifier.fillMaxWidth().background(AppColors.cardBg).padding(bottom = bottomInset.dp).padding(readablePadding(top = AppDimens.space2, bottom = AppDimens.space2)),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space1),
        ) {
            AppTextField(text, { text = it }, i18n("assistant_input_hint"), Modifier.weight(1f), maxLength = MAX_INPUT, imeAction = ImeAction.Send, onImeAction = { send() })
            if (busy) AppIconButton(AppIcons.PAUSE, i18n("assistant_stop"), tint = AppColors.brand, onClick = onStop)
            else AppIconButton(AppIcons.NAVIGATE, i18n("assistant_send"), tint = if (text.isBlank()) AppColors.textHint else AppColors.brand) { send() }
        }
    }

    /** 最后一条还看得见、还没有超过一屏，用户也没有在划 */
    private fun LazyListState.follows(last: Int): Boolean {
        val item = layoutInfo.visibleItemsInfo.firstOrNull { it.index == last } ?: return false
        return !isScrollInProgress && item.size < layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset
    }

    private companion object {
        const val MAX_INPUT = 200
        const val CHARS_PER_LINE = 18
    }
}
