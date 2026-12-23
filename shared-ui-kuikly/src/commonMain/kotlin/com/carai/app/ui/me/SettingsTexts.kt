package com.carai.app.ui.me

import com.carai.app.core.i18n.StringTable
import com.carai.app.core.theme.ThemeMode

internal interface SettingsStrings {
    val title: String
    val appearance: String
    fun themeMode(mode: ThemeMode): String
    val privacy: String
    val revokePrivacy: String
    val revokeTitle: String
    val revokeMessage: String
    val revoke: String
    val general: String
    val language: String
    val followSystem: String
    val systemPermissions: String
    val clearCache: String
    val cleared: String
    val version: String
    val signOut: String
    val signOutTitle: String
}

internal val SettingsTexts = StringTable<SettingsStrings>(zhHans = SettingsZh, en = SettingsEn)

private object SettingsZh : SettingsStrings {
    override val title = "设置"
    override val appearance = "外观"
    override fun themeMode(mode: ThemeMode) = when (mode) {
        ThemeMode.SYSTEM -> "跟随系统"
        ThemeMode.LIGHT -> "浅色"
        ThemeMode.DARK -> "深色"
    }
    override val privacy = "协议与隐私"
    override val revokePrivacy = "撤回隐私授权"
    override val revokeTitle = "撤回隐私授权？"
    override val revokeMessage = "撤回后将停止统计分析，再次使用需要重新同意"
    override val revoke = "撤回"
    override val general = "通用"
    override val language = "语言"
    override val followSystem = "跟随系统"
    override val systemPermissions = "系统权限设置"
    override val clearCache = "清除缓存"
    override val cleared = "已清除"
    override val version = "版本"
    override val signOut = "退出登录"
    override val signOutTitle = "确定退出登录？"
}

private object SettingsEn : SettingsStrings {
    override val title = "Settings"
    override val appearance = "Appearance"
    override fun themeMode(mode: ThemeMode) = when (mode) {
        ThemeMode.SYSTEM -> "System"
        ThemeMode.LIGHT -> "Light"
        ThemeMode.DARK -> "Dark"
    }
    override val privacy = "Terms & privacy"
    override val revokePrivacy = "Withdraw privacy consent"
    override val revokeTitle = "Withdraw privacy consent?"
    override val revokeMessage = "Analytics will stop. You'll be asked to agree again next time you use the app."
    override val revoke = "Withdraw"
    override val general = "General"
    override val language = "Language"
    override val followSystem = "Same as system"
    override val systemPermissions = "System permissions"
    override val clearCache = "Clear cache"
    override val cleared = "Cache cleared"
    override val version = "Version"
    override val signOut = "Sign out"
    override val signOutTitle = "Sign out?"
}
