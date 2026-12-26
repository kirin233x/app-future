package com.carai.app.core.notify

import com.carai.app.core.i18n.tr
import com.carai.app.core.permission.Permission
import com.carai.app.core.permission.PermissionManager
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.storage.KeyValueStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.coroutines.cancellation.CancellationException

/**
 * 通知分类 = Android 通知渠道（用户可以在系统设置里逐个关闭）。渠道建好后重要程度不能再改，要改就换 id。
 * 三端的渠道名称在各自宿主里，新增时一起加。
 */
enum class NotifyChannel(val id: String) {
    /** 车辆提醒：控车结果、异常告警。有声音、横幅 */
    VEHICLE("vehicle"),
    /** 服务：预约、订单 */
    SERVICE("service"),
    /** 活动推荐：静默 */
    MARKETING("marketing"),
    /** 正在进行的事：充电进度。静默 */
    PROGRESS("progress"),
}

/**
 * 一条本地通知。
 * @param id 相同 id 覆盖旧的（同一条指令的「执行中」→「已完成」）
 * @param link 点击后打开的链接（`carai://...`），走路由的外部链接校验，来源记为 push
 * @param progress 0～100，表示一件正在进行的事：静默更新、不能划走，要自己 cancel；30 分钟没更新会自动消失（iOS 除外）。
 * iOS 没有进度条，显示成普通的静默通知，所以百分比也要写在文字里
 */
data class LocalNotification(
    val id: String,
    val title: String,
    val body: String,
    val channel: NotifyChannel = NotifyChannel.SERVICE,
    val link: String? = null,
    val progress: Int? = null,
)

/** 推送通道与设备令牌。[provider]：apns / hms / 厂商通道名，服务端据此选择下发通道 */
data class PushToken(val provider: String, val token: String)

class NotifyException(val code: String, message: String) : Exception(message)

/** SPI：原生 KRPushModule。通知点击由原生直接交给宿主页面栈的 openLink，不经过这里 */
interface NotificationService {
    /** 向系统 / 厂商推送注册并取得设备令牌；没接推送 SDK 时抛 [NotifyException]（code = `not_configured`） */
    suspend fun registerPush(): PushToken
    fun show(notification: LocalNotification)
    fun cancel(id: String)
    fun cancelAll()
    /** 桌面角标；0 = 清除。Android 由桌面自行决定是否显示 */
    fun setBadge(count: Int)
}

/**
 * 通知门面。
 * ```
 * core.notifications.show(LocalNotification("cmd-$id", "车辆已锁好", "3 分钟前远程上锁", NotifyChannel.VEHICLE, "carai://vehicle_control"))
 * core.notifications.requestPermission()   // 在用户能理解用途的时机调用，不要一启动就弹
 * ```
 * 推送令牌由 [refreshToken] 取得，变化后由业务层上报到服务端（domain 的 PushRegistrar）。
 */
class Notifications(
    private val service: NotificationService,
    private val permissions: PermissionManager,
    private val kv: KeyValueStore,
) {
    private val _token = MutableStateFlow<PushToken?>(null)
    /** 最近一次取得的推送令牌；系统可能随时更换 */
    val token: StateFlow<PushToken?> = _token.asStateFlow()

    suspend fun isAllowed(): Boolean = permissions.status(Permission.NOTIFICATIONS).isGranted

    suspend fun requestPermission(): AppResult<Unit> = permissions.require(Permission.NOTIFICATIONS)

    /**
     * 是否该引导用户开启通知：没授权，且离上次引导超过 [intervalMs]。返回 true 时已记录本次引导。
     */
    suspend fun shouldGuide(nowMs: Long, intervalMs: Long = 7 * 24 * 3600_000L): Boolean {
        if (isAllowed()) return false
        if (nowMs - kv.getLong(KEY_GUIDED, 0) < intervalMs) return false
        kv.putLong(KEY_GUIDED, nowMs)
        return true
    }

    suspend fun refreshToken(): AppResult<PushToken> = try {
        val t = service.registerPush()
        _token.value = t
        AppResult.Success(t)
    } catch (e: CancellationException) {
        throw e
    } catch (e: NotifyException) {
        AppResult.Failure(AppError.Platform(e.code, e.message ?: tr("推送不可用", "Push is unavailable")))
    } catch (e: Throwable) {
        AppResult.Failure(AppError.Unknown(e.message ?: tr("推送不可用", "Push is unavailable"), e))
    }

    /** 没有通知权限时系统会忽略 */
    fun show(notification: LocalNotification) = service.show(notification)
    fun cancel(id: String) = service.cancel(id)
    fun cancelAll() = service.cancelAll()
    fun setBadge(count: Int) = service.setBadge(count.coerceAtLeast(0))

    private companion object {
        const val KEY_GUIDED = "notify.guidedAt"
    }
}

class FakeNotificationService(var token: PushToken? = PushToken("fake", "token-1")) : NotificationService {
    val shown = LinkedHashMap<String, LocalNotification>()
    var badgeCount = 0
        private set
    override suspend fun registerPush(): PushToken = token ?: throw NotifyException("not_configured", tr("未接入推送", "Push isn't set up"))
    override fun show(notification: LocalNotification) { shown[notification.id] = notification }
    override fun cancel(id: String) { shown.remove(id) }
    override fun cancelAll() = shown.clear()
    override fun setBadge(count: Int) { badgeCount = count }
}
