package com.carai.app.ui.genui.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.ui.genui.chat.ChatController
import com.carai.app.ui.genui.chat.ChatItem
import com.carai.app.uikit.theme.AppColors
import com.carai.app.ui.genui.render.DemoButton
import com.carai.app.ui.genui.render.RenderEnv
import com.carai.app.ui.genui.render.RenderNode
import com.carai.app.ui.genui.render.Tokens
import com.carai.app.ui.genui.render.VehicleControlPanel
import com.carai.app.domain.genui.dsl.UiNode
import com.carai.app.domain.genui.tools.VehicleScenario
import com.carai.app.uikit.components.Text
import com.carai.app.uikit.components.overlay.reportKeyboard
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.border
import com.tencent.kuikly.compose.foundation.clickable
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.PaddingValues
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.foundation.lazy.LazyRow
import com.tencent.kuikly.compose.foundation.lazy.items
import com.tencent.kuikly.compose.foundation.lazy.rememberLazyListState
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.foundation.text.BasicTextField
import com.tencent.kuikly.compose.material3.CircularProgressIndicator
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.semantics.Role
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.compose.ui.unit.sp

private val QUICK_QUESTIONS = listOf("我的车现在怎么样", "附近有充电站吗", "帮我开空调", "打开后备箱", "DSL 容错演示")

@Composable
fun DemoScreen(controller: ChatController, topInset: Float, bottomInset: Float) {
    var input by remember { mutableStateOf("") }
    var showSettings by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val items = controller.items

    LaunchedEffect(items.size) {
        if (items.isNotEmpty()) listState.animateScrollToItem(items.size - 1)
    }

    val env = RenderEnv(
        onAction = { action, label -> controller.onAction(action, label) },
        cards = mapOf("VehicleControlPanel" to { node, _, key -> VehicleControlPanel(controller, node.enumProp("command"), key) }),
    )

    Column(Modifier.fillMaxSize().background(Tokens.pageBg)) {
        Header(controller, topInset, showSettings) { showSettings = !showSettings }
        if (showSettings) SettingsPanel(controller)

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            state = listState,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(items, key = { it.id }) { item -> ChatRow(item, controller, env) }
        }

        // 快捷问题
        LazyRow(
            modifier = Modifier.fillMaxWidth().background(Tokens.cardBg),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(QUICK_QUESTIONS) { q ->
                Box(
                    Modifier.clip(RoundedCornerShape(16.dp)).background(Tokens.brandSoft)
                        .clickable(role = Role.Button) { controller.ask(q) }
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Text(q, color = Tokens.brand, fontSize = 13.sp)
                }
            }
        }

        // 输入框
        Row(
            Modifier.fillMaxWidth().background(Tokens.cardBg)
                .padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 10.dp + bottomInset.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.weight(1f).height(42.dp).clip(RoundedCornerShape(21.dp)).background(Tokens.subtleBg)
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (input.isEmpty()) Text("问问你的车…", color = Tokens.textSecondary, fontSize = Tokens.bodySize)
                BasicTextField(
                    value = input,
                    onValueChange = { input = it },
                    singleLine = true,
                    textStyle = TextStyle(color = Tokens.textPrimary, fontSize = Tokens.bodySize),
                    modifier = Modifier.fillMaxWidth().reportKeyboard(),
                )
            }
            Box(Modifier.width(8.dp))
            DemoButton(
                label = "发送",
                enabled = input.isNotBlank() && !controller.busy.value,
                modifier = Modifier.width(72.dp),
            ) {
                controller.ask(input)
                input = ""
            }
        }
    }
}

@Composable
private fun Header(controller: ChatController, topInset: Float, settingsOpen: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(Tokens.cardBg).padding(start = 16.dp, end = 12.dp, top = (topInset + 10).dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("AI 助手", color = Tokens.textPrimary, fontSize = 19.sp, fontWeight = FontWeight.Bold)
            Text(
                (if (controller.online.value) "在线 · ${controller.modelName}" else "离线样例") + " · 车况：${controller.scenario.value.label}",
                color = Tokens.textSecondary, fontSize = 12.sp,
            )
        }
        Box(
            Modifier.clip(RoundedCornerShape(16.dp)).background(if (settingsOpen) Tokens.brand else Tokens.brandSoft)
                .clickable(role = Role.Button, onClick = onToggle).padding(horizontal = 14.dp, vertical = 7.dp)
        ) {
            Text("设置", color = if (settingsOpen) AppColors.textOnBrand else Tokens.brand, fontSize = 14.sp)
        }
    }
}

@Composable
private fun SettingsPanel(controller: ChatController) {
    Column(
        Modifier.fillMaxWidth().background(Tokens.cardBg).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        SettingRow("模式") {
            Segment(listOf("离线" to false, "在线" to true), controller.online.value) { controller.setOnline(it) }
        }
        if (!controller.onlineAvailable) {
            Text("在线模式需要在 local.properties 配置 llm.baseUrl / llm.apiKey / llm.model", color = Tokens.warning, fontSize = 12.sp)
        }
        SettingRow("车况数据") {
            Segment(VehicleScenario.entries.map { it.label to it }, controller.scenario.value) { controller.setScenario(it) }
        }
        SettingRow("其他") {
            Segment(listOf("车控正常" to false, "模拟车控失败" to true), controller.simulateFailure.value) { controller.setSimulateFailure(it) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Segment(listOf("显示解析日志" to true, "隐藏日志" to false), controller.showLogs.value) { controller.showLogs.value = it }
            Box(Modifier.width(4.dp))
            Box(
                Modifier.clip(RoundedCornerShape(14.dp)).border(1.dp, Tokens.divider, RoundedCornerShape(14.dp))
                    .clickable(role = Role.Button) { controller.clear() }.padding(horizontal = 12.dp, vertical = 6.dp)
            ) { Text("清空对话", color = Tokens.textBody, fontSize = 13.sp) }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Tokens.divider))
    }
}

@Composable
private fun SettingRow(title: String, content: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = Tokens.textBody, fontSize = 14.sp, modifier = Modifier.width(72.dp))
        content()
    }
}

@Composable
private fun <T> Segment(options: List<Pair<String, T>>, selected: T, onSelect: (T) -> Unit) {
    Row(Modifier.clip(RoundedCornerShape(14.dp)).background(Tokens.subtleBg).padding(2.dp)) {
        options.forEach { (label, value) ->
            val on = value == selected
            Box(
                Modifier.clip(RoundedCornerShape(12.dp)).background(if (on) Tokens.brand else Tokens.subtleBg)
                    .clickable(role = Role.Button) { onSelect(value) }.padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(label, color = if (on) AppColors.textOnBrand else Tokens.textBody, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun ChatRow(item: ChatItem, controller: ChatController, env: RenderEnv) {
    when (item) {
        is ChatItem.User -> Row(Modifier.fillMaxWidth()) {
            Box(Modifier.weight(1f))
            Box(
                Modifier.clip(RoundedCornerShape(16.dp)).background(Tokens.userBubble).padding(horizontal = 14.dp, vertical = 10.dp)
            ) { Text(item.text, color = AppColors.textOnBrand, fontSize = Tokens.bodySize) }
        }
        is ChatItem.Loading -> Row(
            Modifier.clip(RoundedCornerShape(16.dp)).background(Tokens.cardBg).padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Tokens.brand, strokeWidth = 2.dp)
            Box(Modifier.width(8.dp))
            Text(item.hint, color = Tokens.textSecondary, fontSize = 14.sp)
        }
        is ChatItem.Notice -> Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Text(item.text, color = Tokens.textSecondary, fontSize = 12.sp)
        }
        is ChatItem.Control -> CardShell {
            VehicleControlPanel(controller, item.command, "control-${item.id}")
        }
        is ChatItem.Assistant -> AssistantCard(item, controller, env)
    }
}

@Composable
private fun CardShell(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Tokens.radiusCard)).background(Tokens.cardBg).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(Tokens.gap),
    ) { content() }
}

@Composable
private fun AssistantCard(item: ChatItem.Assistant, controller: ChatController, env: RenderEnv) {
    val result = item.result
    var expanded by remember { mutableStateOf(false) }
    CardShell {
        val root: UiNode? = result.root
        when {
            root != null -> RenderNode(root, result.data, env, "card-${item.id}")
            result.error != null -> Text(result.error!!, color = Tokens.danger, fontSize = 14.sp)
            else -> Text("模型输出无法渲染（详见解析日志）", color = Tokens.danger, fontSize = 14.sp)
        }
        if (controller.showLogs.value) {
            val issueCount = result.issues.size
            Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { expanded = !expanded }, verticalAlignment = Alignment.CenterVertically) {
                Text(
                    item.source + (if (result.trace.isNotEmpty()) " · 工具 ${result.trace.size} 次" else "") +
                        " · 解析问题 $issueCount 条",
                    color = if (issueCount > 0) Tokens.warning else Tokens.textSecondary,
                    fontSize = 11.sp,
                    modifier = Modifier.weight(1f),
                )
                Text(if (expanded) "收起" else "详情", color = Tokens.brand, fontSize = 11.sp)
            }
            if (expanded) {
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Tokens.subtleBg).padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    result.trace.forEach { Text("→ $it", color = Tokens.textBody, fontSize = 11.sp) }
                    result.issues.forEach { Text("• $it", color = if (it.fatal) Tokens.danger else Tokens.warning, fontSize = 11.sp) }
                    if (result.rawDsl.isNotEmpty()) {
                        Text("原始 DSL：", color = Tokens.textSecondary, fontSize = 11.sp)
                        Text(result.rawDsl.take(3000), color = Tokens.textSecondary, fontSize = 10.sp)
                    }
                }
            }
        }
    }
}
