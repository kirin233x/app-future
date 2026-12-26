package com.carai.app.core.bridge

import com.carai.app.core.bridge.NativeModuleNames as M
import com.carai.app.core.platform.ScreenOrientation
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.appCatching
import com.carai.app.core.platform.AppShortcut
import com.carai.app.core.platform.HapticType
import com.carai.app.core.platform.NetworkType
import com.carai.app.core.platform.SystemState
import com.carai.app.core.platform.SystemService
import kotlinx.coroutines.withTimeoutOrNull

/** 系统能力（KRSystemModule）。协议见 docs/modules/bridge.md */
class NativeSystemService(private val channel: NativeChannel) : SystemService {
    private fun post(method: String, vararg p: Pair<String, Any?>) {
        runCatching { channel.post(M.SYSTEM, method, nativeArgs(*p)) }
    }
    override fun setStatusBarDarkContent(darkContent: Boolean) = post("setStatusBarStyle", "darkContent" to darkContent)
    override fun openAppSettings() = post("openAppSettings")
    override fun copyToClipboard(text: String) = post("copyToClipboard", "text" to text)
    override fun dial(phone: String) = post("dial", "phone" to phone)
    override fun share(text: String, url: String?, title: String?) = post("share", "text" to text, "url" to url, "title" to title)
    override fun vibrate(type: HapticType) = post("vibrate", "type" to type.id)
    override fun setKeepScreenOn(on: Boolean) = post("setKeepScreenOn", "on" to on)
    override fun setSecureScreen(on: Boolean) = post("setSecureScreen", "on" to on)
    /** {value: 0..1}；-1 = 恢复系统亮度 */
    override fun setBrightness(value: Float?) = post("setBrightness", "value" to (value?.coerceIn(0f, 1f) ?: -1f))
    override fun setOrientation(orientation: ScreenOrientation) = post("setOrientation", "orientation" to orientation.id)

    /** 异步单次：{url} → {ok:true, opened:bool} */
    override suspend fun openUrl(url: String): Boolean = ask("openUrl", "url" to url)?.flag("opened") ?: false
    /** 异步单次：{url} → {ok:true, can:bool} */
    override suspend fun canOpenUrl(url: String): Boolean = ask("canOpenUrl", "url" to url)?.flag("can") ?: false
    /** 异步单次：{} → {ok:true, type: wifi|cellular|ethernet|none|unknown} */
    override suspend fun networkType(): NetworkType = NetworkType.of(ask("networkType")?.str("type"))

    /** 异步多次：{} → {event:"progress", network, dark, language, fontScale, reduceMotion, foreground}，只带变化的字段；首次带全部。cancelObserve 取消 */
    override fun observe(onChange: (SystemState) -> Unit): () -> Unit {
        val release = runCatching {
            channel.call(M.SYSTEM, "observe", "{}") { raw ->
                val r = NativeResult(parseNativeObject(raw))
                onChange(
                    SystemState(
                        network = r.str("network").ifBlank { null }?.let(NetworkType::of),
                        dark = r.str("dark").ifBlank { null }?.let { it == "true" || it == "1" },
                        language = r.str("language").ifBlank { null },
                        fontScale = r.str("fontScale").toFloatOrNull(),
                        reduceMotion = r.str("reduceMotion").ifBlank { null }?.let { it == "true" || it == "1" },
                        foreground = r.str("foreground").ifBlank { null }?.let { it == "true" || it == "1" },
                    ),
                )
                false
            }
        }.getOrNull()
        return {
            release?.invoke()
            post("cancelObserve")
        }
    }

    /** 异步单次：{id} → {ok:true}（初始化完成）/ {ok:false, code: unsupported|failed, message} */
    override suspend fun initSdk(id: String): AppResult<Unit> = request("initSdk", "id" to id)
    /** 异步单次：{items:[{id,title,link}]} → {ok:true} / {ok:false, code: unsupported|failed, message} */
    override suspend fun setShortcuts(items: List<AppShortcut>): AppResult<Unit> = request("setShortcuts", "items" to items.map(::shortcutArgs))
    /** 异步单次：{} → {ok:true, can:bool} */
    override suspend fun canPinShortcut(): Boolean = ask("canPinShortcut")?.flag("can") ?: false
    /** 异步单次：{id, title, link} → {ok:true}（已弹出系统确认框）/ {ok:false, code: unsupported|failed, message} */
    override suspend fun pinShortcut(item: AppShortcut): AppResult<Unit> = request("pinShortcut", *shortcutArgs(item).toList().toTypedArray())

    private fun shortcutArgs(item: AppShortcut) = mapOf("id" to item.id, "title" to item.title, "link" to item.link)

    /** 和 [ask] 一样，但把失败原因交给调用方 */
    private suspend fun request(method: String, vararg p: Pair<String, Any?>): AppResult<Unit> {
        val r = appCatching { withTimeoutOrNull(5_000) { channel.await(M.SYSTEM, method, nativeArgs(*p)) } }
        val reply = when (r) {
            is AppResult.Failure -> return r
            is AppResult.Success -> r.value ?: return AppResult.Failure(AppError.Platform("timeout", "系统没有响应"))
        }
        return if (reply.ok) AppResult.Success(Unit) else AppResult.Failure(AppError.Platform(reply.code, reply.message.ifEmpty { "当前系统不支持" }))
    }

    private suspend fun ask(method: String, vararg p: Pair<String, Any?>): NativeResult? =
        runCatching { withTimeoutOrNull(5_000) { channel.await(M.SYSTEM, method, nativeArgs(*p)) } }.getOrNull()?.takeIf { it.ok }

    private fun NativeResult.flag(key: String) = str(key).let { it == "true" || it == "1" }
}
