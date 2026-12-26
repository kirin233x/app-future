package com.carai.app.ui.debug

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.net.LoggingInterceptor
import com.carai.app.domain.AppGraph
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppSwitch
import com.carai.app.uikit.components.AppTextField
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.ListItem
import com.carai.app.uikit.components.LocalOverlay
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp

/** 请求日志：打印什么、是否脱敏、是否校验证书、按请求 key 或接口路径过滤 */
@Composable
internal fun NetworkSection(graph: AppGraph, onOutput: (String) -> Unit) {
    val overlay = LocalOverlay.current
    val log = graph.httpDebug
    var headers by remember { mutableStateOf(log.headers) }
    var body by remember { mutableStateOf(log.body) }
    var mask by remember { mutableStateOf(log.mask) }
    var skipTls by remember { mutableStateOf(log.skipTlsVerify) }
    var filter by remember { mutableStateOf("") }

    ListItem("打印请求头", showArrow = false, trailing = { AppSwitch(headers, { log.headers = it; headers = log.headers }) })
    ListItem("打印参数和内容", showArrow = false, trailing = { AppSwitch(body, { log.body = it; body = log.body }) })
    ListItem("脱敏", subtitle = "关闭只影响电脑上看到的控制台日志，这里始终脱敏；正式包不能关", showArrow = false, trailing = {
        AppSwitch(mask, { log.mask = it; mask = log.mask })
    })
    ListItem("跳过证书校验", subtitle = "联调自签名接口用，对所有域名生效；用完请关掉，正式包无效", showArrow = false, trailing = {
        AppSwitch(skipTls, { log.skipTlsVerify = it; skipTls = log.skipTlsVerify })
    })
    AppTextField(filter, { filter = it }, "请求 key 或接口路径，不填看全部")
    fun lines() = graph.core.memoryLog.entries().filter { it.tag == LoggingInterceptor.TAG }.joinToString("\n") { it.message }.let { filterRequests(it, filter.trim()) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AppButton("查看", Modifier.weight(1f), variant = ButtonVariant.Secondary) { onOutput(lines().takeLast(MAX_SHOWN).ifEmpty { "（没有匹配的请求）" }) }
        AppButton("复制", Modifier.weight(1f), variant = ButtonVariant.Secondary) {
            graph.core.system.copyToClipboard(lines())
            overlay.toast("已复制")
        }
    }
}

/** 命中 [text] 的请求，连同它的请求头、内容、结果一起返回（每行都带同一个 key） */
internal fun filterRequests(log: String, text: String): String {
    if (text.isEmpty()) return log
    val lines = log.split('\n')
    fun key(line: String) = line.substringAfter('[', "").substringBefore(']')
    val keys = lines.filter { text in it }.map(::key).toSet()
    return lines.filter { key(it) in keys }.joinToString("\n")
}

private const val MAX_SHOWN = 6_000
