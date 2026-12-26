package com.carai.app.ui.demo

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.AppLanguage
import com.carai.app.core.json.AppJson
import com.carai.app.core.json.LenientBooleanSerializer
import com.carai.app.core.json.LenientIntSerializer
import com.carai.app.core.json.LenientListSerializer
import com.carai.app.core.json.LenientStringSerializer
import com.carai.app.core.json.SafeEnumSerializer
import com.carai.app.core.json.ServerTimeSerializer
import com.carai.app.core.result.AppResult
import com.carai.app.core.theme.FontSizeMode
import com.carai.app.core.time.DateTimes
import com.carai.app.domain.community.FeedChannel
import com.carai.app.domain.community.Post
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppDivider
import com.carai.app.uikit.components.InfoRow
import com.carai.app.uikit.components.ListItem
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.OfflineBanner
import com.carai.app.uikit.components.SegmentedControl
import com.carai.app.uikit.components.SwitchItem
import com.carai.app.uikit.i18n.AppFormats
import com.carai.app.uikit.i18n.UiStrings
import com.carai.app.uikit.i18n.current
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.theme.AppSkins
import com.carai.app.uikit.util.rememberSafeScope
import com.carai.app.uikit.util.throttleClick
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.border
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.size
import com.tencent.kuikly.compose.foundation.shape.CircleShape
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page
import kotlinx.coroutines.launch

/** 横切能力演示：主题包 / 字号、语言、离线与写队列、容错序列化、崩溃监控 */
@Page(Pages.DEMO_INFRA)
internal class InfraDemoPage : AppPage() {
    @Composable
    override fun Content() {
        DemoScaffold(InfraTexts.current().title, topInset, bottomInset) {
            section("主题 / Theme") { ThemeDemo() }
            section("国际化 / I18n") { I18nDemo() }
            section("离线 / Offline") { OfflineDemo() }
            section("序列化 / JSON") { JsonDemo() }
            section("崩溃监控 / Crash") { CrashDemo() }
        }
    }

    @Composable
    private fun ThemeDemo() {
        val theme = graph.core.theme
        val skin by theme.skin.collectAsState()
        val font by theme.fontSize.collectAsState()
        val s = InfraTexts.current()
        Row(Modifier.fillMaxWidth()) {
            AppSkins.all.forEach { item ->
                val selected = AppSkins.of(skin) === item
                Column(
                    Modifier.weight(1f).throttleClick { theme.setSkin(item.id) },
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(AppDimens.space2),
                ) {
                    Box(Modifier.size(44.dp).border(2.dp, if (selected) AppColors.brand else Color.Transparent, CircleShape), contentAlignment = Alignment.Center) {
                        Box(Modifier.size(32.dp).background(item.preview, CircleShape))
                    }
                    Text(item.name.current(), maxLines = 1, style = TextStyle(fontSize = AppFonts.tiny, color = if (selected) AppColors.brand else AppColors.textSecondary))
                }
            }
        }
        SegmentedControl(FontSizeMode.entries.map(s::fontSize), FontSizeMode.entries.indexOf(font), Modifier.fillMaxWidth()) { theme.setFontSize(FontSizeMode.entries[it]) }
        InfoRow(s.fontScale, "×${AppFormats.current.number(theme.fontScale.collectAsState().value.toDouble(), 2)}")
    }

    @Composable
    private fun I18nDemo() {
        val i18n = graph.core.i18n
        val selected by i18n.selected.collectAsState()
        val s = InfraTexts.current()
        val f = AppFormats.current
        val options = listOf<AppLanguage?>(null) + AppLanguage.entries
        SegmentedControl(options.map { it?.nativeName ?: s.system }, options.indexOf(selected), Modifier.fillMaxWidth()) { i18n.select(options[it]) }
        val now = graph.clock.now()
        InfoRow(s.date, f.date(now))
        InfoRow(s.relative, f.relative(DateTimes.fromMillis(now.toEpochMilliseconds() - 26 * 3600_000L), now))
        InfoRow(s.count, "${f.count(1_234_567)}  /  ${f.number(1234567.5, 2)}")
        InfoRow(s.plural, "${s.items(1)}  /  ${s.items(3)}")
        InfoRow(s.server, i18n.remote.text("promo.title", fallback = s.fallback))
        InfoRow(s.header, i18n.acceptLanguage)
    }

    @Composable
    private fun OfflineDemo() {
        val core = graph.core
        val overlay = LocalOverlay.current
        val scope = rememberSafeScope("infra_demo")
        val s = InfraTexts.current()
        val online by core.network.online.collectAsState()
        val type by core.network.type.collectAsState()
        val tasks by core.offline.tasks.collectAsState()
        val stale by graph.community.communityRepository.feedStaleSince.collectAsState()
        var post by remember { mutableStateOf<Post?>(null) }
        fun load() {
            scope.launch {
                when (val r = graph.community.communityRepository.feed(FeedChannel.RECOMMEND, null, 5)) {
                    is AppResult.Success -> post = r.value.items.firstOrNull()
                    is AppResult.Failure -> overlay.toast(r.error.userMessage)
                }
            }
        }
        OfflineBanner(stale)
        SwitchItem(s.simulateOffline, !online && core.network.simulated, { core.network.simulateOffline(it) })
        InfoRow(s.network, type.id)
        InfoRow(s.queue, s.items(tasks.size))
        post?.let { p ->
            AppDivider()
            ListItem(p.content.take(14), (if (p.liked) "♥ " else "♡ ") + p.likes, showArrow = false, onClick = {
                scope.launch {
                    when (val r = graph.community.toggleLike(p)) {
                        is AppResult.Success -> post = r.value
                        is AppResult.Failure -> overlay.toast(r.error.userMessage)
                    }
                }
            })
        }
        AppButton(s.loadFeed, Modifier.fillMaxWidth(), variant = ButtonVariant.Secondary) { load() }
        val stats = remember(post, stale) { core.cache.stats() }
        InfoRow(s.cache, "${s.items(stats.entries)}  ${stats.chars / 1024} KB")
    }

    @Composable
    private fun JsonDemo() {
        // 模型字段上的写法见 core 的 LenientSerializers.kt；这里直接用序列化器演示输入与结果
        InfoRow("Int", "\"3\"  →  " + AppJson.decodeFromString(LenientIntSerializer, "\"3\"").toString())
        InfoRow("String", "1001  →  " + AppJson.decodeFromString(LenientStringSerializer, "1001"))
        InfoRow("Boolean", "1  →  " + AppJson.decodeFromString(LenientBooleanSerializer, "1").toString())
        InfoRow("List", "null  →  " + AppJson.decodeFromString(LenientListSerializer(LenientStringSerializer), "null").toString())
        InfoRow("Enum", "\"refunding\"  →  " + AppJson.decodeFromString(DemoStateSerializer, "\"refunding\"").name)
        InfoRow("Time", "1796891400  →  " + DateTimes.format(AppJson.decodeFromString(ServerTimeSerializer, "1796891400")))
    }

    @Composable
    private fun CrashDemo() {
        val core = graph.core
        val overlay = LocalOverlay.current
        val scope = rememberSafeScope("infra_demo")
        val s = InfraTexts.current()
        val records by core.crash.records.collectAsState()
        val copied = UiStrings.current.copied
        InfoRow(s.records, s.items(records.size))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppDimens.space2)) {
            AppButton(s.report, Modifier.weight(1f), variant = ButtonVariant.Secondary) {
                core.crash.report(IllegalStateException("demo"), "infra demo")
                overlay.toast(s.recorded)
            }
            AppButton(s.throwInScope, Modifier.weight(1f), variant = ButtonVariant.Secondary) {
                scope.launch { error("demo coroutine failure") }
                overlay.toast(s.recorded)
            }
        }
        records.firstOrNull()?.let { r ->
            ListItem(r.type, "×${r.count}", showArrow = false, onClick = { core.system.copyToClipboard(r.dump()); overlay.toast(copied) })
        }
        if (graph.config.debug) {
            AppButton(s.crashPage, Modifier.fillMaxWidth(), variant = ButtonVariant.Danger) { throw IllegalStateException("demo page crash") }
            AppButton(s.openDebug, Modifier.fillMaxWidth(), variant = ButtonVariant.Secondary) { Router.push(Pages.DEBUG) }
        }
    }
}

private enum class DemoState { PAID, UNKNOWN }

private object DemoStateSerializer : SafeEnumSerializer<DemoState>("DemoState", DemoState.entries, DemoState.UNKNOWN)
