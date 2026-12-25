package com.carai.app.ui.router

import com.carai.app.core.platform.AppShortcut
import com.carai.app.domain.scene.Scene

/** 桌面快捷方式。页面必须是 `exported = true`；鸿蒙的在 ohosApp 的 shortcuts_config.json，改这里时一起改 */
internal object DesktopShortcuts {
    /** 长按 App 图标出现的菜单 */
    val menu = listOf(
        AppShortcut("control", "远程控车", "carai://${Pages.VEHICLE_CONTROL}"),
        AppShortcut("scenes", "用车场景", "carai://${Pages.SCENES}"),
        AppShortcut("charging", "附近充电站", "carai://${Pages.CHARGING_STATIONS}"),
    )

    /** 只打开场景页并询问，不会直接执行：别的 App 也能打开同样的链接 */
    fun scene(scene: Scene) = AppShortcut("scene_${scene.id}", scene.name, "carai://${Pages.SCENES}?run=${scene.id}")
}
