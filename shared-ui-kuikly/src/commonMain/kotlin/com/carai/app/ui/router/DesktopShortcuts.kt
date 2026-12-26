package com.carai.app.ui.router

import com.carai.app.core.i18n.i18n
import com.carai.app.core.platform.AppShortcut

/** 桌面快捷方式。页面必须是 `exported = true`；鸿蒙的在 ohosApp 的 shortcuts_config.json，改这里时一起改 */
internal object DesktopShortcuts {
    /** 长按 App 图标出现的菜单 */
    val menu get() = listOf(
        AppShortcut("control", i18n("router_remote_control"), "carai://${Pages.VEHICLE_CONTROL}"),
        AppShortcut("scenes", i18n("common_scenes"), "carai://${Pages.SCENES}"),
        AppShortcut("charging", i18n("common_chargers_nearby"), "carai://${Pages.CHARGING_STATIONS}"),
    )

    /** 只打开场景页并询问，不会直接执行：别的 App 也能打开同样的链接 */
    fun scene(id: String, name: String) = AppShortcut("scene_$id", name, "carai://${Pages.SCENES}?run=$id")
}
