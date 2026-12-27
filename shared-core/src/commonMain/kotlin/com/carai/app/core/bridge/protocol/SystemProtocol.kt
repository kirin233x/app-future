// 由 tools/protocol/gen.py 根据 shared-core/protocol/KRSystemModule.json 生成，不要手改
package com.carai.app.core.bridge.protocol

import com.carai.app.core.bridge.NativeChannel
import com.carai.app.core.bridge.NativeResult
import com.carai.app.core.bridge.await
import com.carai.app.core.bridge.nativeArgs
import com.carai.app.core.bridge.nativeMap
import com.carai.app.core.bridge.parseNativeObject

internal object SystemProtocol {
    const val MODULE = "KRSystemModule"
    const val VERSION = 1

    fun setStatusBarStyle(native: NativeChannel, darkContent: Boolean) =
        native.post(MODULE, "setStatusBarStyle", nativeArgs("darkContent" to darkContent))

    fun openAppSettings(native: NativeChannel) =
        native.post(MODULE, "openAppSettings", "{}")

    fun copyToClipboard(native: NativeChannel, text: String) =
        native.post(MODULE, "copyToClipboard", nativeArgs("text" to text))

    /** 页面栈指令，每种 op 用哪些字段见[页面栈协议](#页面栈协议) */
    fun navigate(native: NativeChannel, op: String, seq: Int, id: String? = null, page: String? = null, params: Map<String, Any?>? = null, transition: String? = null, delta: Int? = null, from: String? = null, target: String? = null) =
        native.post(MODULE, "navigate", nativeArgs("op" to op, "seq" to seq, "id" to id, "page" to page, "params" to params, "transition" to transition, "delta" to delta, "from" to from, "target" to target))

    /** 宿主通道下的日志落地（Logcat / NSLog / hilog），内容已脱敏 */
    fun log(native: NativeChannel, level: String, tag: String, message: String) =
        native.post(MODULE, "log", nativeArgs("level" to level, "tag" to tag, "message" to message))

    /** 打开拨号盘，不直接拨出，不要权限 */
    fun dial(native: NativeChannel, phone: String) =
        native.post(MODULE, "dial", nativeArgs("phone" to phone))

    fun setKeepScreenOn(native: NativeChannel, on: Boolean) =
        native.post(MODULE, "setKeepScreenOn", nativeArgs("on" to on))

    /** 禁止截屏；iOS 只能在切到后台时遮住画面 */
    fun setSecureScreen(native: NativeChannel, on: Boolean) =
        native.post(MODULE, "setSecureScreen", nativeArgs("on" to on))

    fun setBrightness(native: NativeChannel, value: Double) =
        native.post(MODULE, "setBrightness", nativeArgs("value" to value))

    /** 大屏上系统可能忽略 */
    fun setOrientation(native: NativeChannel, orientation: String) =
        native.post(MODULE, "setOrientation", nativeArgs("orientation" to orientation))

    /** 触感反馈 */
    fun vibrate(native: NativeChannel, type: String) =
        native.post(MODULE, "vibrate", nativeArgs("type" to type))

    /** http(s) 用浏览器，其他 scheme 交给系统（地图、电话） */
    suspend fun openUrl(native: NativeChannel, url: String): OpenUrl {
        val r = native.await(MODULE, "openUrl", nativeArgs("url" to url))
        if (!r.ok) throw NativeException(r.code, r.message)
        return OpenUrl(r)
    }

    class OpenUrl(r: NativeResult) {
        val opened: Boolean = r.boolField("opened")
    }

    /** 有没有装能处理这个 scheme 的 App；要登记在 Android `<queries>`、iOS `LSApplicationQueriesSchemes`、鸿蒙 `querySchemes` */
    suspend fun canOpenUrl(native: NativeChannel, url: String): CanOpenUrl {
        val r = native.await(MODULE, "canOpenUrl", nativeArgs("url" to url))
        if (!r.ok) throw NativeException(r.code, r.message)
        return CanOpenUrl(r)
    }

    class CanOpenUrl(r: NativeResult) {
        val can: Boolean = r.boolField("can")
    }

    suspend fun networkType(native: NativeChannel): NetworkType {
        val r = native.await(MODULE, "networkType", "{}")
        if (!r.ok) throw NativeException(r.code, r.message)
        return NetworkType(r)
    }

    class NetworkType(r: NativeResult) {
        val type: String = r.stringField("type")
    }

    /** 初始化完成后回调，由启动任务调用，见 [startup](startup.md) */
    suspend fun initSdk(native: NativeChannel, id: String): Unit {
        val r = native.await(MODULE, "initSdk", nativeArgs("id" to id))
        if (!r.ok) throw NativeException(r.code, r.message)
    }

    object InitSdkErrors {
        const val UNSUPPORTED = "unsupported"  // 没有接入
        const val FAILED = "failed"  // 系统返回失败
    }

    /** 长按桌面图标的菜单，整组替换 */
    suspend fun setShortcuts(native: NativeChannel, items: List<SetShortcutsItem>): Unit {
        val r = native.await(MODULE, "setShortcuts", nativeArgs("items" to items.map { it.toMap() }))
        if (!r.ok) throw NativeException(r.code, r.message)
    }

    class SetShortcutsItem(val id: String, val title: String, val link: String) {
        fun toMap() = nativeMap("id" to id, "title" to title, "link" to link)
    }

    object SetShortcutsErrors {
        const val UNSUPPORTED = "unsupported"  // 这一端或当前桌面不支持
        const val FAILED = "failed"  // 系统返回失败
    }

    /** iOS、鸿蒙恒为 false */
    suspend fun canPinShortcut(native: NativeChannel): CanPinShortcut {
        val r = native.await(MODULE, "canPinShortcut", "{}")
        if (!r.ok) throw NativeException(r.code, r.message)
        return CanPinShortcut(r)
    }

    class CanPinShortcut(r: NativeResult) {
        val can: Boolean = r.boolField("can")
    }

    /** 系统确认框弹出就算成功 */
    suspend fun pinShortcut(native: NativeChannel, id: String, title: String, link: String): Unit {
        val r = native.await(MODULE, "pinShortcut", nativeArgs("id" to id, "title" to title, "link" to link))
        if (!r.ok) throw NativeException(r.code, r.message)
    }

    object PinShortcutErrors {
        const val UNSUPPORTED = "unsupported"  // 这一端或当前桌面不支持
        const val FAILED = "failed"  // 系统返回失败
    }

    /** 第一次带全部状态，之后只带变化的 */
    fun observe(native: NativeChannel, onEvent: (ObserveEvent) -> Unit): () -> Unit =
        native.call(MODULE, "observe", "{}") { raw ->
            val event = observeEvent(NativeResult(parseNativeObject(raw)))
            onEvent(event)
            event.last
        }

    private fun observeEvent(r: NativeResult): ObserveEvent = try {
        when {
            r.str("event") == "progress" -> ObserveEvent.Changed(r)
            else -> ObserveEvent.Broken("不认识的事件 ${r.str("event")}")
        }
    } catch (e: NativeException) {
        ObserveEvent.Broken(e.message.orEmpty())
    }

    /** [last]：之后不会再有回调 */
    sealed class ObserveEvent(val last: Boolean) {
        class Changed(r: NativeResult) : ObserveEvent(false) {
            val network: String? = r.optional("network") { stringField(it) }
            val dark: String? = r.optional("dark") { stringField(it) }
            val language: String? = r.optional("language") { stringField(it) }  // BCP-47
            val fontScale: String? = r.optional("fontScale") { stringField(it) }
            val reduceMotion: String? = r.optional("reduceMotion") { stringField(it) }
            val screenReader: String? = r.optional("screenReader") { stringField(it) }  // 读屏（TalkBack、旁白、屏幕朗读）开着没有
            val foreground: String? = r.optional("foreground") { stringField(it) }
            val memory: String? = r.optional("memory") { stringField(it) }  // 是事件不是状态，每次收到系统提醒都推一条，不去重
        }
        class Broken(val reason: String) : ObserveEvent(false)  // 原生没有按协议返回
    }

    fun cancelObserve(native: NativeChannel) =
        native.post(MODULE, "cancelObserve", "{}")
}
