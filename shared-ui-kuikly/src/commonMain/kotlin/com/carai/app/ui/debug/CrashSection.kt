package com.carai.app.ui.debug

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.carai.app.core.CoreGraph
import com.carai.app.core.time.DateTimes
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppDivider
import com.carai.app.uikit.components.InfoRow
import com.carai.app.uikit.components.ListItem
import com.carai.app.uikit.components.LocalOverlay
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp

/** 调试面板的崩溃记录：点一条看详情（在输出区），可复制全部 */
@Composable
internal fun CrashSection(core: CoreGraph, onDetail: (String) -> Unit) {
    val overlay = LocalOverlay.current
    val records by core.crash.records.collectAsState()
    InfoRow("上报", if (core.crash.uploadEnabled) "已开启" else "未同意隐私协议，只存本地")
    if (records.isEmpty()) {
        InfoRow("记录", "暂无")
        return
    }
    records.take(MAX_SHOWN).forEach { r ->
        AppDivider()
        val state = if (r.pending) "未上报" else "已上报"
        ListItem(r.type, "${DateTimes.formatMillis(r.timeMillis, "MM-dd HH:mm")}  ×${r.count}  $state", onClick = { onDetail(r.dump()) })
    }
    if (records.size > MAX_SHOWN) InfoRow("更多", "还有 ${records.size - MAX_SHOWN} 条，复制后查看")
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AppButton("复制全部", Modifier.weight(1f), variant = ButtonVariant.Secondary) {
            core.system.copyToClipboard(records.joinToString("\n\n==========\n\n") { it.dump() })
            overlay.toast("已复制")
        }
        AppButton("清空", Modifier.weight(1f), variant = ButtonVariant.Secondary) { core.crash.clear(); onDetail("") }
    }
}

private const val MAX_SHOWN = 5
