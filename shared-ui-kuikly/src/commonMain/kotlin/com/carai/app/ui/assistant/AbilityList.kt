package com.carai.app.ui.assistant

import androidx.compose.runtime.Composable
import com.carai.app.core.i18n.tr
import com.carai.app.domain.assistant.AppSkill
import com.carai.app.domain.assistant.AssistantFunction
import com.carai.app.domain.assistant.FunctionRisk
import com.carai.app.domain.assistant.SkillGroup
import com.carai.app.ui.common.HintText
import com.carai.app.uikit.components.Chip
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.theme.AppDimens
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.ExperimentalLayoutApi
import com.tencent.kuikly.compose.foundation.layout.FlowRow
import com.tencent.kuikly.compose.foundation.layout.PaddingValues
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.foundation.lazy.items
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp

/** 「能做什么」：内容全部来自功能登记表，模块注册了新功能这里自动出现。点一条等于替用户说出那句话 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AbilityList(groups: List<Pair<SkillGroup, List<AssistantFunction>>>, onSay: (String) -> Unit) {
    LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(AppDimens.space4)) {
        items(groups, key = { it.first.name }) { (group, functions) ->
            Column(verticalArrangement = Arrangement.spacedBy(AppDimens.space2)) {
                HintText(group.title)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(AppDimens.space2), verticalArrangement = Arrangement.spacedBy(AppDimens.space2)) {
                    functions.filter { it.name != AppSkill.HELP }.forEach { f -> Chip(f.suggestion, selected = false, icon = AppIcons.SHIELD.takeIf { f.risk == FunctionRisk.HIGH }) { onSay(f.suggestion) } }
                }
            }
        }
        item(key = "note") { HintText(tr("带盾牌的操作，执行前会先请你确认并验证身份", "Actions with a shield ask you to confirm and verify your identity first")) }
    }
}
