package com.carai.app.ui.agreement

import com.carai.app.core.i18n.text

internal object AgreementTexts {
    val agreement by text(zh = "协议", en = "Agreement")
    val agreementNotFound by text(zh = "协议不存在", en = "Agreement not found")
    fun version(version: Int) = text(zh = "版本 $version", en = "Version $version").value
    val decline by text(zh = "不同意", en = "Decline")
    val agreeAndContinue by text(zh = "同意并继续", en = "Agree and continue")
    val termsAndPrivacy by text(zh = "服务协议与隐私保护", en = "Terms and privacy")
    val notNow by text(zh = "暂不同意", en = "Not now")
    val mustAgree by text(zh = "需要同意后才能使用 CarAI", en = "You need to agree before using CarAI")
    fun link(title: String) = text(zh = "《$title》", en = title).value
}
