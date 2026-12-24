package com.carai.app.domain.web

import com.carai.app.core.CoreGraph
import com.carai.app.core.mask.Masker
import com.carai.app.core.media.MediaSource
import com.carai.app.core.media.PickOptions
import com.carai.app.core.media.PickedImage
import com.carai.app.core.platform.HapticType
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.flatMap
import com.carai.app.core.result.map
import com.carai.app.core.router.LinkSource
import com.carai.app.core.router.RouteRequirement
import com.carai.app.core.web.WebCallException
import com.carai.app.core.web.WebMethod
import com.carai.app.core.web.WebModule
import com.carai.app.core.web.WebScopes
import com.carai.app.core.web.WebTopic
import com.carai.app.domain.router.LoginRequired
import com.carai.app.domain.session.SessionManager
import com.carai.app.domain.upload.UploadRepository
import com.carai.app.domain.upload.UploadScene
import com.carai.app.domain.vehicle.VehicleManager
import kotlinx.coroutines.flow.map

/** 所有网站都能用的方法：界面反馈、分享、读取主题和语言 */
class BasicWebModule(private val core: CoreGraph) : WebModule {
    override val methods = listOf(
        WebMethod("app.info", WebScopes.BASIC, "平台、版本、主题、语言") {
            mapOf("platform" to core.device.platformName, "version" to core.device.appVersion, "dark" to core.theme.isDark.value, "language" to core.i18n.language.value.tag)
        },
        WebMethod("ui.toast", WebScopes.BASIC, "提示：{text}") { it.page.toast(it.params.str("text").take(MAX_TOAST)) },
        WebMethod("ui.confirm", WebScopes.BASIC, "确认框：{title, message}，返回 true / false") { c ->
            c.page.confirm(c.params.str("title").take(MAX_TITLE), c.params.strOrNull("message").orEmpty().take(MAX_TEXT))
        },
        WebMethod("page.close", WebScopes.BASIC, "关闭网页：{result}，result 交给打开网页的页面") { c -> c.page.close(c.params.raw["result"]?.toString()) },
        WebMethod("page.setTitle", WebScopes.BASIC, "设置标题：{title}") { c -> c.page.setTitle(c.params.str("title").take(MAX_TITLE)) },
        WebMethod("page.confirmLeave", WebScopes.BASIC, "有没提交的内容，用户返回时先问一句：{message}；提交后传空串取消") { c ->
            c.page.setLeaveHint(c.params.strOrNull("message").orEmpty().trim().take(MAX_LEAVE_HINT))
        },
        WebMethod("page.open", WebScopes.BASIC, "打开链接：{url}，carai:// 只能打开对外开放的页面，https 新开一个网页") { c -> open(c.params.str("url"), c.scene.id) },
        WebMethod("system.share", WebScopes.BASIC, "系统分享：{text, url, title}") { c ->
            core.system.share(c.params.str("text").take(MAX_TEXT), c.params.strOrNull("url"), c.params.strOrNull("title"))
        },
        WebMethod("system.copy", WebScopes.BASIC, "复制：{text}") { c -> core.system.copyToClipboard(c.params.str("text").take(MAX_TEXT)) },
        WebMethod("system.vibrate", WebScopes.BASIC, "震动：{type}，light / medium / heavy / success / warning / error") { c ->
            core.system.vibrate(HapticType.entries.firstOrNull { it.id == c.params.strOrNull("type") } ?: HapticType.LIGHT)
        },
    )

    override val topics = listOf(
        WebTopic("theme", WebScopes.BASIC, "深浅色变化：{dark}") { core.theme.isDark.map { mapOf("dark" to it) } },
        WebTopic("language", WebScopes.BASIC, "语言变化：{language}") { core.i18n.language.map { mapOf("language" to it.tag) } },
        WebTopic("network", WebScopes.BASIC, "网络变化：{online}") { core.network.online.map { mapOf("online" to it) } },
        WebTopic("foreground", WebScopes.BASIC, "前后台变化：{foreground}") { core.lifecycle.foreground.map { mapOf("foreground" to it) } },
    )

    private fun open(url: String, scene: String): Boolean {
        val opened = when {
            url.startsWith("https://", ignoreCase = true) -> core.router.webPage?.let { core.router.push(it, mapOf("url" to url, "scene" to scene)) } ?: false
            else -> core.router.openUrl(url, LinkSource.H5)
        }
        return if (opened) true else throw WebCallException("invalid_url", "不能打开这个链接")
    }

    private companion object {
        const val MAX_TOAST = 60
        const val MAX_TITLE = 40
        const val MAX_LEAVE_HINT = 80
        const val MAX_TEXT = 2000
    }
}

/** 设备能力，系统授权框照常出现 */
class DeviceWebModule(private val core: CoreGraph) : WebModule {
    override val methods = listOf(
        WebMethod("device.location", WebScopes.DEVICE, "当前位置（GCJ-02）：{latitude, longitude, accuracy}") {
            core.location.current().map { mapOf("latitude" to it.latitude, "longitude" to it.longitude, "accuracy" to it.accuracy) }
        },
        WebMethod("device.scan", WebScopes.DEVICE, "扫码，返回码的内容；用户取消时失败，code = cancelled") { core.scanner.scan().map { it.raw } },
        WebMethod("device.dial", WebScopes.DEVICE, "打开拨号界面：{phone}") { core.system.dial(it.params.str("phone")) },
    )
}

/** 登录态。网页永远拿不到令牌，只能换一张短期、一次性、只对这个域名有效的票据 */
class AccountWebModule(private val core: CoreGraph, private val session: SessionManager, private val tickets: WebTicketRepository) : WebModule {
    override val methods = listOf(
        WebMethod("account.profile", WebScopes.ACCOUNT, "用户昵称、头像、脱敏手机号；未登录返回 null") { profile() },
        WebMethod("account.login", WebScopes.ACCOUNT, "未登录时打开登录页；返回是否已登录。登录结果用 session 事件监听") { requireLogin() },
        WebMethod("account.ticket", WebScopes.ACCOUNT, "登录票据：{ticket, expiresInSeconds}，网页交给自己的服务端换登录态") { c ->
            if (!session.isLoggedIn) AppResult.Failure(AppError.Unauthorized("请先登录"))
            else tickets.create(c.origin).map { mapOf("ticket" to it.ticket, "expiresInSeconds" to it.expiresInSeconds) }
        },
    )

    override val topics = listOf(WebTopic("session", WebScopes.ACCOUNT, "登录状态变化：用户信息或 null") { session.state.map { profile() } })

    private fun requireLogin(): Boolean = core.router.ensure(LoginRequired as RouteRequirement)

    private fun profile(): Map<String, Any?>? = session.current?.takeIf { session.isLoggedIn }?.user
        ?.let { mapOf("nickname" to it.nickname, "avatar" to it.avatar, "phone" to Masker.phone(it.phone)) }
}

/** 选图并上传。网页只拿到上传后的地址，读不到手机里的文件；选哪几张由用户在系统相册里决定 */
class MediaWebModule(private val core: CoreGraph, private val session: SessionManager, private val uploads: UploadRepository) : WebModule {
    override val methods = listOf(
        WebMethod("media.uploadImages", WebScopes.ACCOUNT, "选图并上传：{count, source}，count 最多 9，source 为 album / camera；返回图片地址数组。用户取消时失败，code = cancelled") { c ->
            if (!session.isLoggedIn) AppResult.Failure(AppError.Unauthorized("请先登录"))
            else {
                val source = MediaSource.entries.firstOrNull { it.id == c.params.strOrNull("source") } ?: MediaSource.ALBUM
                core.media.pickImages(PickOptions(source, maxCount = c.params.int("count", 1))).flatMap { upload(it) }
            }
        },
    )

    /** 有一张失败就整体失败，网页不用处理「传了一半」 */
    private suspend fun upload(images: List<PickedImage>): AppResult<List<String>> {
        val urls = images.map { image ->
            when (val r = uploads.image(image.path, UploadScene.WEB)) {
                is AppResult.Failure -> return r
                is AppResult.Success -> r.value
            }
        }
        return AppResult.Success(urls)
    }
}

/** 车辆信息，只读。控车不开放给网页：需要时打开 App 的控车页 */
class VehicleWebModule(private val vehicles: VehicleManager) : WebModule {
    override val methods = listOf(
        WebMethod("vehicle.current", WebScopes.VEHICLE, "当前车辆：{name, model, plate}，车牌脱敏；没有车返回 null") {
            loaded().map { g -> g.current?.let { mapOf("name" to it.name, "model" to it.model, "plate" to Masker.plate(it.plate)) } }
        },
        WebMethod("vehicle.status", WebScopes.VEHICLE, "车况：{battery, range, odometer, charging}，不含位置") {
            loaded().flatMap { vehicles.refreshStatus() }
                .map { mapOf("battery" to it.batteryPercent, "range" to it.rangeKm, "odometer" to it.odometerKm, "charging" to it.charging) }
        },
    )

    private suspend fun loaded() = if (vehicles.garage.value.loaded) AppResult.Success(vehicles.garage.value) else vehicles.refresh()
}

/** 只给自家网站：打开任意页面、埋点 */
class AppWebModule(private val core: CoreGraph) : WebModule {
    override val methods = listOf(
        WebMethod("app.openPage", WebScopes.APP, "打开 App 页面：{page, params}，照常校验登录、绑车等条件") { c ->
            if (!core.router.push(c.params.str("page"), c.params.map("params"))) throw WebCallException("not_opened", "页面没有打开")
            true
        },
        WebMethod("app.track", WebScopes.APP, "埋点：{name, params}") { c -> core.tracker.track(c.params.str("name"), c.params.map("params") + ("origin" to c.origin)) },
    )
}
