package com.carai.app.core.web

import com.carai.app.core.util.WebUrlRules
import kotlinx.serialization.Serializable

/** 一组 JS 方法的授权单位。自定义权限直接写新的字符串常量 */
object WebScopes {
    /** 任何网站都有：关闭、提示、分享、读取主题和语言 */
    const val BASIC = "basic"
    /** 相机、定位、扫码等设备能力，调用时仍会弹系统授权 */
    const val DEVICE = "device"
    /** 登录态、用户昵称头像 */
    const val ACCOUNT = "account"
    /** 车辆信息 */
    const val VEHICLE = "vehicle"
    /** 打开 App 内任意页面、埋点等，只给自家网站 */
    const val APP = "app"

    val ALL = setOf(BASIC, DEVICE, ACCOUNT, VEHICLE, APP)
}

/**
 * 一类网站的规则。「不同域名不同规则」全部写在这张表里，不在打开网页的地方写。
 *
 * @param hosts 域名（含子域名）；空 = 兜底规则，匹配其他所有网站
 * @param scopes 允许使用的 JS 方法范围
 * @param showHost 标题下方显示域名，提醒用户这不是 App 自己的页面
 * @param blocked 禁止打开
 * @param query 打开时追加的参数，如渠道号
 */
@Serializable
data class WebSite(
    val name: String,
    val hosts: List<String> = emptyList(),
    val scopes: Set<String> = setOf(WebScopes.BASIC),
    val showHost: Boolean = true,
    val blocked: Boolean = false,
    val query: Map<String, String> = emptyMap(),
) {
    internal fun matches(url: String) = hosts.isEmpty() || WebUrlRules(hosts).hostAllowed(url)
}

/** 网站规则表：从上到下取第一条匹配的。没有兜底规则时，其他网站只有基础方法 */
class WebPolicy(private val sites: () -> List<WebSite>) {
    fun siteOf(url: String): WebSite = sites().firstOrNull { it.matches(url) } ?: UNKNOWN

    companion object {
        private val UNKNOWN = WebSite("其他网站")

        /** `https://a.example.com:8443`，与网页里的 `location.origin` 一致；不是网页地址返回 null */
        fun originOf(url: String): String? {
            val scheme = url.substringBefore("://", "").lowercase()
            if (scheme != "https" && scheme != "http") return null
            val host = WebUrlRules.hostOf(url)?.takeIf { it.isNotEmpty() } ?: return null
            val authority = url.substringAfter("://").takeWhile { it != '/' && it != '\\' && it != '?' && it != '#' }.substringAfterLast('@')
            val port = authority.substringAfter(':', "").takeIf { it.isNotEmpty() && it != if (scheme == "https") "443" else "80" }
            return "$scheme://$host" + port?.let { ":$it" }.orEmpty()
        }
    }
}

/**
 * 打开网页的入口。最终权限 = 网站权限 ∩ 入口权限：扫码打开的网页，即使是自家域名也可以少给一些。
 *
 * @param scopes null = 不额外限制
 * @param share 右上角显示分享
 * @param confirmExternal 打开不认识的网站之前先问用户
 */
class WebScene(val id: String, val scopes: Set<String>? = null, val share: Boolean = false, val confirmExternal: Boolean = false)
