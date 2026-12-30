package com.carai.app.uikit.util

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.carai.app.uikit.page.Kit
import com.carai.app.uikit.theme.AppSkins
import com.carai.app.uikit.theme.LocalAppPalette

/**
 * 盖在图片上的内容，颜色看图片深浅，不跟随 App 的深浅色：图片是深的（[dark]）里面就用深色外观的文字和按钮。
 * ```
 * OnPicture(dark = true) { Text("X7", color = AppColors.textPrimary); AppButton("选配") { … } }
 * ```
 */
@Composable
fun OnPicture(dark: Boolean, content: @Composable () -> Unit) {
    val skin by Kit.core.theme.skin.collectAsState()
    val palette = remember(dark, skin) { AppSkins.of(skin).palette(dark) }
    CompositionLocalProvider(LocalAppPalette provides palette, content = content)
}
