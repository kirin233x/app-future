package com.carai.app.ui.pages

import com.carai.app.core.i18n.text

internal object PageTexts {
    val colon by text(zh = "：", en = ": ")
    val pageUnavailable by text(zh = "页面暂时打不开\n请更新到最新版本后再试", en = "This page can't be opened\nUpdate to the latest version and try again")
    fun debugDetail(detail: String) = text(zh = "\n\n[调试] $detail", en = "\n\n[Debug] $detail").value
    val backToHome by text(zh = "回到首页", en = "Back to home")
}
