package com.carai.app.ui.debug

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import com.carai.app.uikit.util.rememberSafeScope
import androidx.compose.runtime.setValue
import com.carai.app.core.config.Experiments
import com.carai.app.core.startup.LaunchGuard
import com.carai.app.core.storage.Paths
import com.carai.app.core.time.DateTimes
import com.carai.app.core.tracker.MemoryTrackerProvider
import com.carai.app.domain.config.AppExperiments
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.demo.DemoScaffold
import com.carai.app.ui.demo.Output
import com.carai.app.ui.demo.section
import com.carai.app.ui.router.Pages
import com.carai.app.domain.config.Flags
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppSwitch
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.AppDivider
import com.carai.app.uikit.components.InfoRow
import com.carai.app.uikit.components.ListItem
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.theme.AppColors
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page
import kotlinx.datetime.Instant
import kotlinx.coroutines.launch

/** 调试面板（仅调试包入口可见）：环境切换 / 网络日志 / 内存日志 / 埋点事件 / 崩溃记录 */
@Page(Pages.DEBUG)
internal class DebugPage : AppPage() {
    @Composable
    override fun Content() {
        val core = graph.core
        val env by graph.env.current.collectAsState()
        val overlay = LocalOverlay.current
        val scope = rememberSafeScope()
        var out by remember { mutableStateOf("") }
        val trackerMemory = remember {
            DebugTrackerMemory.provider.also { if (DebugTrackerMemory.attached.not()) { core.tracker.addProvider(it); DebugTrackerMemory.attached = true } }
        }

        DemoScaffold("调试面板", topInset, bottomInset) {
            section("环境（EnvironmentManager）") {
                InfoRow("当前", "${env.name}  ${env.apiBaseUrl}", AppColors.brand)
                InfoRow("可切换", if (graph.env.switchable) "是（调试包）" else "否（正式包）")
                graph.env.environments.forEachIndexed { i, e ->
                    if (i > 0) AppDivider()
                    ListItem(e.name, if (e.id == env.id) "当前" else e.apiBaseUrl, showArrow = e.id != env.id, onClick = {
                        if (e.id != env.id) scope.launch {
                            if (overlay.confirm("切换到「${e.name}」？", "切换后会退出登录")) {
                                if (graph.env.switchTo(e.id)) overlay.toast("已切换到${e.name}") else overlay.toast("当前包不允许切换")
                            }
                        }
                    })
                }
            }
            if (graph.config.useMockApi) section("接口来源（重启 App 生效）") { ApiSourceSection(graph) }
            section("功能开关（RemoteConfig，本地覆盖）") {
                val values by graph.remoteConfig.values.collectAsState()
                Flags.switches.forEach { key ->
                    val overridden = key.name in graph.remoteConfig.overrides
                    ListItem(key.name, subtitle = if (overridden) "已覆盖，点击恢复" else "跟随服务端", showArrow = false, trailing = {
                        AppSwitch(remember(values) { graph.remoteConfig[key] }, { on -> graph.remoteConfig.override(key.name, on.toString()) })
                    }, onClick = { graph.remoteConfig.override(key.name, null) })
                }
            }
            section("解锁失败提醒（只在本机计数，重新进入刷新）") {
                val s = remember { graph.car.unlockNotice.stats }
                ListItem("符合条件 ${s.eligible}", subtitle = "展示 ${s.shown}，一天内关过而没有展示 ${s.suppressed}", showArrow = false)
                ListItem("展示 ${s.shown}", subtitle = "关闭 ${s.closed}，已解决 ${s.solved}，仍未解决 ${s.unsolved}，有误 ${s.wrong}，后来解锁成功 ${s.laterSuccess}（不等于提醒的功劳）", showArrow = false)
            }
            section("实验（点击切换方案，本地覆盖）") {
                val values by graph.remoteConfig.values.collectAsState()
                AppExperiments.all.forEach { e ->
                    val key = Experiments.forceKey(e)
                    val current = remember(values) { graph.experiments[e] }
                    ListItem(e.id, current, subtitle = if (key.name in graph.remoteConfig.overrides) "已指定，不上报曝光" else "跟随服务端", showArrow = false, onClick = {
                        // 依次切换各方案，最后回到跟随服务端
                        val forced = graph.remoteConfig[key].takeIf { key.name in graph.remoteConfig.overrides }
                        graph.remoteConfig.override(key.name, if (forced == null) e.variants.first() else e.variants.getOrNull(e.variants.indexOf(forced) + 1))
                    })
                }
            }
            section("网络") { NetworkSection(graph) { out = it } }
            section("通知联调") { MessageSection(graph) }
            section("助手联调") { AssistantSection(graph) }
            section("卡片联调") { CardSection(graph) }
            section("回答联调") { AnswerSection(graph) }
            section("网页联调") { WebSection(graph) }
            section("启动任务") {
                AppButton("查看", Modifier.fillMaxWidth(), variant = ButtonVariant.Secondary) {
                    out = core.startup.records.value.joinToString("\n") { "+${it.startMs}ms ${it.name} ${it.stage} ${it.state} ${it.durationMs}ms" }.ifEmpty { "（宿主没有调用 AppHost.start）" }
                }
            }
            section("启动自愈（杀掉 App 再打开生效）") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppButton("用验证过的配置", Modifier.weight(1f), variant = ButtonVariant.Secondary) { core.launchGuard.simulate(LaunchGuard.SUSPECT); overlay.toast("已设置") }
                    AppButton("进安全模式", Modifier.weight(1f), variant = ButtonVariant.Secondary) { core.launchGuard.simulate(LaunchGuard.UNSAFE); overlay.toast("已设置") }
                }
            }
            section("熔断") {
                AppButton("查看", Modifier.fillMaxWidth(), variant = ButtonVariant.Secondary) {
                    out = core.breakers.states.entries.joinToString("\n") { (name, s) -> "$name ${if (s.isOpen) "停用 ${s.coolDownMs / 1000}s" else "正常"} 连续失败 ${s.failures} ${s.reason}" }.ifEmpty { "（还没用到）" }
                }
            }
            section("性能（最近 100 条）") {
                AppButton("查看", Modifier.fillMaxWidth(), variant = ButtonVariant.Secondary) {
                    out = core.perf.records.value.takeLast(40).joinToString("\n") { "${it.name} ${it.durationMs}ms ${it.params.values.joinToString(" ")}" }.ifEmpty { "（暂无）" }
                }
            }
            section("操作追踪（最近 50 次，已脱敏）") {
                AppButton("查看", Modifier.fillMaxWidth(), variant = ButtonVariant.Secondary) {
                    out = core.tracer.records.value.takeLast(15).joinToString("\n\n") { t ->
                        "${t.traceId}\n${t.name} ${t.status} ${t.durationMs}ms" + t.spans.joinToString("") { "\n  +${it.startMs - t.startMs}ms ${it.name} ${it.status} ${it.durationMs}ms ${it.params.values.joinToString(" ")}" }
                    }.ifEmpty { "（暂无）" }
                }
            }
            section("日志（最近 500 条，已脱敏；INFO 以上另存文件）") {
                AppButton("查看日志文件", Modifier.fillMaxWidth(), variant = ButtonVariant.Secondary) {
                    core.fileLog.flush()
                    val dir = core.fileLog.dir
                    out = core.files.list(dir).joinToString("\n") { "$it  ${core.files.size(Paths.join(dir, it)) / 1024} KB" }.ifEmpty { "（还没有日志文件）" }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppButton("查看", Modifier.weight(1f), variant = ButtonVariant.Secondary) {
                        out = core.memoryLog.entries().takeLast(60).joinToString("\n") {
                            "${DateTimes.format(Instant.fromEpochMilliseconds(it.timeMillis), "HH:mm:ss")} ${it.level.name.first()}/${it.tag}: ${it.message.take(200)}"
                        }
                    }
                    AppButton("复制全部", Modifier.weight(1f), variant = ButtonVariant.Secondary) {
                        core.system.copyToClipboard(core.memoryLog.dump())
                        overlay.toast("已复制")
                    }
                    AppButton("清空", Modifier.weight(1f), variant = ButtonVariant.Secondary) { core.memoryLog.clear(); out = "" }
                }
            }
            section("埋点（进入本页后的事件）") {
                AppButton("查看事件", Modifier.fillMaxWidth(), variant = ButtonVariant.Secondary) {
                    out = trackerMemory.events.toList().takeLast(50).joinToString("\n") { "${it.type} ${it.name} ${it.params}" }
                        .ifEmpty { "（暂无，去别的页面点点再回来）" } + "\n\n公共参数：${trackerMemory.commonParams}"
                }
            }
            section("崩溃记录") { CrashSection(core) { out = it } }
            section("输出") { Output(out) }
        }
    }
}

/** 调试面板打开后挂上一个内存埋点通道，便于查看事件 */
private object DebugTrackerMemory {
    val provider = MemoryTrackerProvider()
    var attached = false
}
