package com.carai.app.ui.me

import com.carai.app.core.i18n.i18n
import com.carai.app.core.theme.FontSizeMode
import com.carai.app.core.theme.ThemeMode

internal fun ThemeMode.title(): String = when (this) {
    ThemeMode.SYSTEM -> i18n("me_system_mode")
    ThemeMode.LIGHT -> i18n("me_light_mode")
    ThemeMode.DARK -> i18n("me_dark_mode")
}

internal fun FontSizeMode.title(): String = when (this) {
    FontSizeMode.SYSTEM -> i18n("me_follow_system")
    FontSizeMode.SMALL -> i18n("me_small_font")
    FontSizeMode.STANDARD -> i18n("me_standard_font")
    FontSizeMode.LARGE -> i18n("me_large_font")
    FontSizeMode.XLARGE -> i18n("me_extra_large_font")
}
