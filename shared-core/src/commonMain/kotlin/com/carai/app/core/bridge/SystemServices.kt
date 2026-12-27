package com.carai.app.core.bridge

import com.carai.app.core.bridge.protocol.SystemProtocol
import com.carai.app.core.lifecycle.MemoryLevel
import com.carai.app.core.platform.ScreenOrientation
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.map
import com.carai.app.core.platform.AppShortcut
import com.carai.app.core.platform.HapticType
import com.carai.app.core.platform.NetworkType
import com.carai.app.core.platform.SystemState
import com.carai.app.core.platform.SystemService
import com.carai.app.core.result.getOrNull

/** 系统能力（KRSystemModule）。协议见 docs/modules/bridge.md */
class NativeSystemService(private val channel: NativeChannel) : SystemService {
    private fun post(send: () -> Unit) {
        runCatching(send)
    }
    override fun setStatusBarDarkContent(darkContent: Boolean) = post { SystemProtocol.setStatusBarStyle(channel, darkContent) }
    override fun openAppSettings() = post { SystemProtocol.openAppSettings(channel) }
    override fun copyToClipboard(text: String) = post { SystemProtocol.copyToClipboard(channel, text) }
    override fun dial(phone: String) = post { SystemProtocol.dial(channel, phone) }
    override fun vibrate(type: HapticType) = post { SystemProtocol.vibrate(channel, type.id) }
    override fun setKeepScreenOn(on: Boolean) = post { SystemProtocol.setKeepScreenOn(channel, on) }
    override fun setSecureScreen(on: Boolean) = post { SystemProtocol.setSecureScreen(channel, on) }
    override fun setBrightness(value: Float?) = post { SystemProtocol.setBrightness(channel, value?.coerceIn(0f, 1f)?.toDouble() ?: -1.0) }
    override fun setOrientation(orientation: ScreenOrientation) = post { SystemProtocol.setOrientation(channel, orientation.id) }

    override suspend fun openUrl(url: String): Boolean = nativeResult(TIMEOUT_MS) { SystemProtocol.openUrl(channel, url).opened }.getOrNull() ?: false
    override suspend fun canOpenUrl(url: String): Boolean = nativeResult(TIMEOUT_MS) { SystemProtocol.canOpenUrl(channel, url).can }.getOrNull() ?: false
    override suspend fun networkType(): NetworkType = NetworkType.of(nativeResult(TIMEOUT_MS) { SystemProtocol.networkType(channel).type }.getOrNull())

    override fun observe(onChange: (SystemState) -> Unit): () -> Unit {
        val release = runCatching {
            SystemProtocol.observe(channel) { e ->
                if (e is SystemProtocol.ObserveEvent.Changed) onChange(
                    SystemState(
                        network = e.network?.let(NetworkType::of),
                        dark = e.dark?.let { it == "1" },
                        language = e.language?.ifBlank { null },
                        fontScale = e.fontScale?.toFloatOrNull(),
                        reduceMotion = e.reduceMotion?.let { it == "1" },
                        screenReader = e.screenReader?.let { it == "1" },
                        foreground = e.foreground?.let { it == "1" },
                        memory = MemoryLevel.of(e.memory.orEmpty()),
                    ),
                )
            }
        }.getOrNull()
        return {
            release?.invoke()
            post { SystemProtocol.cancelObserve(channel) }
        }
    }

    override suspend fun initSdk(id: String): AppResult<Unit> = nativeResult(TIMEOUT_MS) { SystemProtocol.initSdk(channel, id) }
    override suspend fun setShortcuts(items: List<AppShortcut>): AppResult<Unit> =
        nativeResult(TIMEOUT_MS) { SystemProtocol.setShortcuts(channel, items.map { SystemProtocol.SetShortcutsItem(it.id, it.title, it.link) }) }
    override suspend fun canPinShortcut(): Boolean = nativeResult(TIMEOUT_MS) { SystemProtocol.canPinShortcut(channel).can }.getOrNull() ?: false
    override suspend fun pinShortcut(item: AppShortcut): AppResult<Unit> = nativeResult(TIMEOUT_MS) { SystemProtocol.pinShortcut(channel, item.id, item.title, item.link) }

    private companion object { const val TIMEOUT_MS = 5_000L }
}
