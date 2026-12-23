package com.carai.app.ui.demo

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.storage.KvIds
import com.carai.app.core.storage.Paths
import com.carai.app.core.time.DateTimes
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.InfoRow
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page

/** 存储演示：MMKV 键值 + 沙盒文件 */
@Page(Pages.DEMO_STORAGE)
internal class StorageDemoPage : AppPage() {
    @Composable
    override fun Content() {
        val kv = remember { graph.core.kv(KvIds.DEFAULT) }
        val files = graph.core.files
        var counter by remember { mutableStateOf(0) }
        var out by remember { mutableStateOf("") }
        val logPath = remember { Paths.join(files.filesDir, "demo/visits.log") }

        LaunchedEffect(Unit) { counter = kv.getInt("demo_counter") }

        DemoScaffold("存储", topInset, bottomInset) {
            section("MMKV（KeyValueStore）") {
                InfoRow("启动次数", graph.settings.launchCount.toString())
                InfoRow("计数器", counter.toString())
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    AppButton("+1", Modifier.weight(1f)) { counter += 1; kv.putInt("demo_counter", counter) }
                    AppButton("清零", Modifier.weight(1f), variant = ButtonVariant.Secondary) { kv.remove("demo_counter"); counter = 0 }
                }
                AppButton("列出所有 key", Modifier.fillMaxWidth(), variant = ButtonVariant.Secondary) { out = kv.keys().joinToString("\n") }
            }
            section("文件（FileSystem）") {
                InfoRow("cacheDir", files.cacheDir)
                InfoRow("filesDir", files.filesDir)
                AppButton("追加一行到 demo/visits.log", Modifier.fillMaxWidth()) {
                    files.writeText(logPath, DateTimes.format(graph.clock.now(), "yyyy-MM-dd HH:mm:ss") + "\n", append = true)
                    out = "大小：${files.size(logPath)} 字节"
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    AppButton("读取", Modifier.weight(1f), variant = ButtonVariant.Secondary) { out = files.readText(logPath) ?: "（文件不存在）" }
                    AppButton("删除", Modifier.weight(1f), variant = ButtonVariant.Secondary) { out = "删除：" + files.delete(logPath) }
                }
                AppButton("列出 cacheDir", Modifier.fillMaxWidth(), variant = ButtonVariant.Secondary) { out = files.list(files.cacheDir).joinToString("\n") }
            }
            section("结果") { Output(out) }
        }
    }
}
