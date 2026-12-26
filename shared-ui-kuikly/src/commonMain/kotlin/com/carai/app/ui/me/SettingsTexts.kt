package com.carai.app.ui.me

import com.carai.app.core.i18n.tr
import com.carai.app.core.theme.FontSizeMode
import com.carai.app.core.theme.ThemeMode

internal fun ThemeMode.title(): String = when (this) {
    ThemeMode.SYSTEM -> tr("跟随系统", "System")
    ThemeMode.LIGHT -> tr("浅色", "Light")
    ThemeMode.DARK -> tr("深色", "Dark")
}

internal fun FontSizeMode.title(): String = when (this) {
    FontSizeMode.SYSTEM -> tr("跟随系统", "Same as system")
    FontSizeMode.SMALL -> tr("小", "Small")
    FontSizeMode.STANDARD -> tr("标准", "Standard")
    FontSizeMode.LARGE -> tr("大", "Large")
    FontSizeMode.XLARGE -> tr("特大", "Extra large")
}
