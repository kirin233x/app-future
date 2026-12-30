package com.carai.app.uikit.util

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import com.carai.app.core.platform.ScreenOrientation
import com.carai.app.uikit.page.Kit
import com.carai.app.uikit.theme.AppColors

/*
 * 屏幕控制：写在页面里，页面被盖住或关闭时自动还原，回到页面时重新生效。
 * 多处同时使用时最后加入的生效。
 */

/** 屏幕常亮：充电大屏、视频、导航 */
@Composable
fun KeepScreenOn(enabled: Boolean = true) = ScreenRequest("awake", true, false, enabled) { Kit.core.system.setKeepScreenOn(it) }

/** 禁止截屏录屏（数字钥匙、证件）。iOS 只能遮住任务列表里的画面 */
@Composable
fun SecureScreen(enabled: Boolean = true) = ScreenRequest("secure", true, false, enabled) { Kit.core.system.setSecureScreen(it) }

/** 屏幕亮度 0..1，出示二维码时调亮 */
@Composable
fun ScreenBrightness(value: Float, enabled: Boolean = true) =
    ScreenRequest<Float?>("brightness", value, null, enabled) { Kit.core.system.setBrightness(it) }

/** 锁定方向。大屏设备上可能被系统忽略，布局不能依赖它一定生效 */
@Composable
fun LockOrientation(orientation: ScreenOrientation, enabled: Boolean = true) =
    ScreenRequest("orientation", orientation, ScreenOrientation.AUTO, enabled) { Kit.core.system.setOrientation(it) }

/** 页面顶部是深色图片时，状态栏用浅色文字；离开后恢复成跟随主题的 */
@Composable
fun LightStatusBar(enabled: Boolean = true) =
    ScreenRequest("status_bar", false, !AppColors.isDark, enabled) { Kit.core.system.setStatusBarDarkContent(it) }

@Composable
private fun <T> ScreenRequest(kind: String, value: T, default: T, enabled: Boolean, apply: (T) -> Unit) {
    val active = rememberPageVisible() && enabled
    DisposableEffect(kind, value, active) {
        val token = Any()
        if (active) apply(ScreenRequests.add(kind, token, value))
        onDispose { if (active) apply(ScreenRequests.remove(kind, token, default)) }
    }
}

/**
 * 进程级登记表。从 A 页打开 B 页时，B 的请求可能先于 A 的还原到达，而 iOS、鸿蒙的设置是整个窗口共用的：
 * 所以还原时看还有没有别的页面在要求，而不是直接恢复默认值。
 */
internal object ScreenRequests {
    private val requests = LinkedHashMap<String, List<Pair<Any, Any?>>>()

    fun <T> add(kind: String, token: Any, value: T): T {
        requests[kind] = requests[kind].orEmpty() + (token to value)
        return value
    }

    /** 返回还原后应当生效的值 */
    @Suppress("UNCHECKED_CAST")
    fun <T> remove(kind: String, token: Any, default: T): T {
        val rest = requests[kind].orEmpty().filterNot { it.first === token }
        requests[kind] = rest
        return if (rest.isEmpty()) default else rest.last().second as T
    }
}
