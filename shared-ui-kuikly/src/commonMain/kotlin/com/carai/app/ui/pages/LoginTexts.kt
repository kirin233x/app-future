package com.carai.app.ui.pages

import com.carai.app.core.i18n.StringTable

internal interface LoginStrings {
    val signIn: String
    val title: String
    val phoneHint: String
    val codeHint: String
    val codeSent: String
    fun mockCode(code: String): String
}

internal val LoginTexts = StringTable<LoginStrings>(zhHans = LoginZh, en = LoginEn)

private object LoginZh : LoginStrings {
    override val signIn = "登录"
    override val title = "手机号登录"
    override val phoneHint = "请输入手机号"
    override val codeHint = "验证码"
    override val codeSent = "验证码已发送"
    override fun mockCode(code: String) = "Mock 环境验证码：$code"
}

private object LoginEn : LoginStrings {
    override val signIn = "Sign in"
    override val title = "Sign in with your phone"
    override val phoneHint = "Phone number"
    override val codeHint = "Code"
    override val codeSent = "Code sent"
    override fun mockCode(code: String) = "Mock code: $code"
}
