package com.carai.app.domain.user

import com.carai.app.core.i18n.text

internal object UserTexts {
    val nicknameRequired by text(zh = "昵称不能为空", en = "Nickname can't be empty")
    fun nicknameTooLong(max: Int) = text(zh = "昵称最多 $max 个字", en = "Up to $max characters").value
}
