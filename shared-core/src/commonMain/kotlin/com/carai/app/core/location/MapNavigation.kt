package com.carai.app.core.location

import com.carai.app.core.i18n.tr
import com.carai.app.core.net.Url
import com.carai.app.core.platform.PlatformType

/** 一个可用于导航的地图 App。[url] 交给 `SystemService.openUrl` 打开 */
data class MapApp(val id: String, val name: String, val url: String)

/**
 * 拉起外部地图导航（不嵌入地图 SDK）。用法：
 * ```
 * val apps = MapNavigation.apps(device.platform, dest).filter { system.canOpenUrl(it.url) }
 * // ActionSheet 让用户选 → system.openUrl(app.url)；一个都没有时用 webFallback
 * ```
 * - 目的地坐标传 **GCJ-02**（国内地图通用）；WGS84 先用 [CoordinateConverter] 转。
 * - iOS 需要在 Info.plist 的 LSApplicationQueriesSchemes 声明 scheme，Android 11+ 需要 manifest `<queries>`，否则 canOpenUrl 恒为 false。
 */
object MapNavigation {
    const val SOURCE = "carai"

    fun apps(platform: PlatformType, lat: Double, lng: Double, name: String): List<MapApp> {
        val n = Url.encode(name)
        val list = mutableListOf<MapApp>()
        // 高德
        list += if (platform == PlatformType.IOS) {
            MapApp("amap", tr("高德地图", "Amap"), "iosamap://path?sourceApplication=$SOURCE&dlat=$lat&dlon=$lng&dname=$n&dev=0&t=0")
        } else {
            MapApp("amap", tr("高德地图", "Amap"), "amapuri://route/plan/?sourceApplication=$SOURCE&dlat=$lat&dlon=$lng&dname=$n&dev=0&t=0")
        }
        // 百度（声明 coord_type=gcj02，无需转 BD09）
        list += MapApp("baidu", tr("百度地图", "Baidu Maps"), "baidumap://map/direction?destination=latlng:$lat,$lng%7Cname:$n&coord_type=gcj02&mode=driving&src=$SOURCE")
        // 腾讯
        list += MapApp("tencent", tr("腾讯地图", "Tencent Maps"), "qqmap://map/routeplan?type=drive&tocoord=$lat,$lng&to=$n&referer=$SOURCE")
        when (platform) {
            PlatformType.IOS -> list += MapApp("apple", tr("Apple 地图", "Apple Maps"), "http://maps.apple.com/?daddr=$lat,$lng&dirflg=d")
            PlatformType.OHOS, PlatformType.ANDROID -> list += MapApp("petal", tr("花瓣地图", "Petal Maps"), "petalmaps://navigation?daddr=$lat,$lng&type=drive")
            PlatformType.UNKNOWN -> Unit
        }
        return list
    }

    /** 都没装时：高德网页版导航（浏览器打开） */
    fun webFallback(lat: Double, lng: Double, name: String): String =
        "https://uri.amap.com/navigation?to=$lng,$lat,${Url.encode(name)}&mode=car&coordinate=gaode&src=$SOURCE"
}
