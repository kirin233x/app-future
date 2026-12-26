package com.carai.app.ui.me

import com.carai.app.core.theme.FontSizeMode
import com.carai.app.core.theme.ThemeMode

internal fun ThemeMode.title(): String = when (this) {
    ThemeMode.SYSTEM -> MeTexts.systemMode
    ThemeMode.LIGHT -> MeTexts.lightMode
    ThemeMode.DARK -> MeTexts.darkMode
}

internal fun FontSizeMode.title(): String = when (this) {
    FontSizeMode.SYSTEM -> MeTexts.followSystem
    FontSizeMode.SMALL -> MeTexts.smallFont
    FontSizeMode.STANDARD -> MeTexts.standardFont
    FontSizeMode.LARGE -> MeTexts.largeFont
    FontSizeMode.XLARGE -> MeTexts.extraLargeFont
}
