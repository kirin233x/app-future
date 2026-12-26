package com.carai.app.ui.demo

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import com.carai.app.uikit.util.rememberSafeScope
import androidx.compose.runtime.setValue
import com.carai.app.core.cache.CachePolicy
import com.carai.app.core.location.Geo
import com.carai.app.core.location.MapNavigation
import com.carai.app.core.media.MediaSource
import com.carai.app.core.media.PickOptions
import com.carai.app.core.platform.HapticType
import com.carai.app.core.result.AppResult
import com.carai.app.core.share.ShareContent
import com.carai.app.core.util.Formats
import com.carai.app.core.util.PollStep
import com.carai.app.core.util.poll
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.ImageGrid
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.SheetAction
import com.carai.app.uikit.components.localImageUrl
import com.carai.app.uikit.components.share.share
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer

/** 演示用事件：事件类型定义在发出它的模块里 */
private data class DemoPinged(val count: Int)

/** 车控 App 基础能力演示：图片和视频选择、录音、生物识别、拨号 / 分享 / 震动 / 外链、地图导航、缓存、事件、轮询 */
@Page(Pages.DEMO_CAPABILITY)
internal class CapabilityDemoPage : AppPage() {
    @Composable
    override fun Content() {
        val core = graph.core
        val scope = rememberSafeScope()
        val overlay = LocalOverlay.current
        var picked by remember { mutableStateOf<List<String>>(emptyList()) }
        var out by remember { mutableStateOf("") }
        var events by remember { mutableStateOf("") }

        LaunchedEffect(Unit) {
            core.events.events<DemoPinged>().collect { events = "收到事件 DemoPinged(${it.count})" }
        }

        DemoScaffold("车控 App 能力", topInset, bottomInset) {
            section("图片选择（MediaService → KRMediaModule）") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppButton("相册（最多 9 张）", Modifier.weight(1f), variant = ButtonVariant.Secondary) {
                        scope.launch {
                            when (val r = core.media.pickImages(PickOptions(MediaSource.ALBUM, maxCount = 9))) {
                                is AppResult.Success -> { picked = r.value.map { localImageUrl(it.path) }; out = r.value.joinToString("\n") { "${it.width}x${it.height} ${Formats.trimZero((it.size / 1024.0).toString().take(6))}KB" } }
                                is AppResult.Failure -> overlay.toast(r.error.userMessage)
                            }
                        }
                    }
                    AppButton("拍照", Modifier.weight(1f), variant = ButtonVariant.Secondary) {
                        scope.launch {
                            when (val r = core.media.takePhoto()) {
                                is AppResult.Success -> picked = r.value.map { localImageUrl(it.path) }
                                is AppResult.Failure -> overlay.toast(r.error.userMessage)
                            }
                        }
                    }
                }
                ImageGrid(picked) { overlay.previewImages(picked, it) }
            }
            section("选视频 / 拍视频（MediaService.pickVideos）") { VideoSection(core) }
            section("录音与播放（AudioRecorder / AudioPlayer → KRAudioModule）") { AudioSection(core) }
            section("生物识别（BiometricAuth → KRBiometricModule）") {
                AppButton("验证后解锁车辆", Modifier.fillMaxWidth()) {
                    scope.launch {
                        val a = core.biometric.availability()
                        if (!a.available) { overlay.toast("不可用：${a.reason ?: a.type.id}"); return@launch }
                        when (val r = core.biometric.authenticate("验证身份以解锁车辆")) {
                            is AppResult.Success -> { core.system.vibrate(HapticType.SUCCESS); overlay.toast("验证通过（${a.type.id}）") }
                            is AppResult.Failure -> overlay.toast(r.error.userMessage)
                        }
                    }
                }
            }
            section("系统（SystemService）") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppButton("拨打客服", Modifier.weight(1f), variant = ButtonVariant.Secondary) { core.system.dial("4000000000") }
                    AppButton("分享", Modifier.weight(1f), variant = ButtonVariant.Secondary) {
                        scope.launch { overlay.share(ShareContent.Link("https://example.com/share", "CarAI", "来看看 CarAI")) }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppButton("震动", Modifier.weight(1f), variant = ButtonVariant.Secondary) { core.system.vibrate(HapticType.MEDIUM) }
                    AppButton("网络类型", Modifier.weight(1f), variant = ButtonVariant.Secondary) {
                        scope.launch { val t = core.system.networkType(); out = "网络：${t.id}（${if (t.isOnline) "在线" else "离线"}）" }
                    }
                }
            }
            section("地图导航（MapNavigation + canOpenUrl）") {
                AppButton("导航到门店（天安门示例坐标）", Modifier.fillMaxWidth()) {
                    scope.launch {
                        val lat = 39.908823; val lng = 116.397470; val name = "CarAI 体验中心"
                        val installed = MapNavigation.apps(core.device.platform, lat, lng, name).filter { core.system.canOpenUrl(it.url) }
                        if (installed.isEmpty()) { core.system.openUrl(MapNavigation.webFallback(lat, lng, name)); return@launch }
                        val i = overlay.actionSheet(installed.map { SheetAction(it.name) }, "选择地图") ?: return@launch
                        if (!core.system.openUrl(installed[i].url)) overlay.toast("打开失败")
                    }
                }
                AppButton("距离 / 方位计算", Modifier.fillMaxWidth(), variant = ButtonVariant.Secondary) {
                    val d = Geo.distanceMeters(39.9088, 116.3975, 39.9990, 116.3270)
                    val b = Geo.bearingDegrees(39.9088, 116.3975, 39.9990, 116.3270)
                    out = "天安门 → 颐和园附近：${Formats.distance(d)}，方位 ${Geo.directionName(b)}"
                }
            }
            section("缓存（CacheStore）/ 事件（EventBus）/ 轮询（poll）") {
                AppButton("缓存优先再刷新（CACHE_THEN_NETWORK）", Modifier.fillMaxWidth(), variant = ButtonVariant.Secondary) {
                    scope.launch {
                        val lines = mutableListOf<String>()
                        core.cache.load("demo:list", ListSerializer(String.serializer()), maxAgeMs = 60_000, policy = CachePolicy.CACHE_THEN_NETWORK) {
                            AppResult.Success(listOf("item@${core.clock.nowMillis() % 100000}"))
                        }.collect { r ->
                            lines += when (r) {
                                is AppResult.Success -> "${if (r.value.fromCache) "缓存" else "网络"}：${r.value.value}"
                                is AppResult.Failure -> "失败：${r.error.userMessage}"
                            }
                            out = lines.joinToString("\n")
                        }
                    }
                }
                var pings by remember { mutableStateOf(0) }
                AppButton("发事件（跨页面通知，如发帖成功刷新列表）", Modifier.fillMaxWidth(), variant = ButtonVariant.Secondary) { core.events.post(DemoPinged(++pings)) }
                AppButton("轮询控车指令结果（第 3 次成功）", Modifier.fillMaxWidth(), variant = ButtonVariant.Secondary) {
                    scope.launch {
                        val r = overlay.withLoading("执行中") {
                            poll(intervalMs = 500, timeoutMs = 5_000) { attempt -> if (attempt >= 2) PollStep.Done("已锁车") else PollStep.Continue }
                        }
                        out = when (r) { is AppResult.Success -> "轮询结果：${r.value}"; is AppResult.Failure -> "失败：${r.error.userMessage}" }
                    }
                }
                Output(events)
            }
            section("输出") { Output(out.ifEmpty { "（点击上面的按钮）" }) }
        }
    }
}
