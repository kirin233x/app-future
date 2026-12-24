package com.carai.app.ui.me

import com.carai.app.core.i18n.StringTable
import com.carai.app.core.theme.FontSizeMode
import com.carai.app.core.theme.ThemeMode

internal interface SettingsStrings {
    val title: String
    val appearance: String
    fun themeMode(mode: ThemeMode): String
    val skin: String
    val fontSize: String
    fun fontSizeMode(mode: FontSizeMode): String
    val privacy: String
    val revokePrivacy: String
    val revokeTitle: String
    val revokeMessage: String
    val revoke: String
    val general: String
    val language: String
    val followSystem: String
    val systemPermissions: String
    val reduceMotion: String
    val reduceMotionHint: String
    val notifications: String
    val notificationsOn: String
    val notificationsOff: String
    val cloudAssistant: String
    val cloudAssistantHint: String
    val upToDate: String
    fun newVersion(v: String): String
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
    override val skin = "主题色"
    override val fontSize = "字号"
    override fun fontSizeMode(mode: FontSizeMode) = when (mode) {
        FontSizeMode.SYSTEM -> "跟随系统"
        FontSizeMode.SMALL -> "小"
        FontSizeMode.STANDARD -> "标准"
        FontSizeMode.LARGE -> "大"
        FontSizeMode.XLARGE -> "特大"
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
    override val reduceMotion = "减弱动效"
    override val reduceMotionHint = "减少位移和循环动画"
    override val notifications = "消息通知"
    override val notificationsOn = "已开启"
    override val notificationsOff = "未开启"
    override val cloudAssistant = "助手使用云端大模型"
    override val cloudAssistantHint = "手机上听不懂的话会发到云端理解；关闭后只在手机上处理"
    override val upToDate = "已是最新版本"
    override fun newVersion(v: String) = "发现新版本 $v"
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
    override val skin = "Accent colour"
    override val fontSize = "Text size"
    override fun fontSizeMode(mode: FontSizeMode) = when (mode) {
        FontSizeMode.SYSTEM -> "Same as system"
        FontSizeMode.SMALL -> "Small"
        FontSizeMode.STANDARD -> "Standard"
        FontSizeMode.LARGE -> "Large"
        FontSizeMode.XLARGE -> "Extra large"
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
    override val reduceMotion = "Reduce motion"
    override val reduceMotionHint = "Fewer moving and looping effects"
    override val notifications = "Notifications"
    override val notificationsOn = "On"
    override val notificationsOff = "Off"
    override val cloudAssistant = "Cloud assistant"
    override val cloudAssistantHint = "Requests the phone can't understand are sent to the cloud. Off: on-device only"
    override val upToDate = "You're up to date"
    override fun newVersion(v: String) = "Version $v available"
    override val clearCache = "Clear cache"
    override val cleared = "Cache cleared"
    override val version = "Version"
    override val signOut = "Sign out"
    override val signOutTitle = "Sign out?"
}
