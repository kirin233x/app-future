package com.carai.app.ui.demo

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.crypto.Digest
import com.carai.app.core.mask.Masker
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.flatMap
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.AppTextField
import com.carai.app.uikit.components.InfoRow
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.core.annotations.Page

/** 测试用 RSA-2048 公钥（仅演示加密调用，私钥不在 App 内） */
private const val DEMO_RSA_PUBLIC_KEY = """-----BEGIN PUBLIC KEY-----
MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEAwmNgiQ9Ol6hdJ/aj8hot
Tregs2SRIXXM9mbXg/LO+stsUfcR9TKDVVAyIgIFzGE7UbmhF+ffy6DdicCmO37k
QJCwgADKxNVJLHAgmf86qAfDhyFvRcnmt+dRB2iypPs87t5DuKHJknl+mJ/wiqZ6
qbruVKVwQC7ROrspZBBPGxkn6WfI+yXT5JCLV7nTncKiDRlkD0IqnDesDAnQCIDj
DODsgeXJqTsEqcllPV7nZgZXBpXoSLzxWiYsleg59m8j+Hi7gYB5QLitZqp5+afm
SWzmx0I3lsQrGOEAI+IGeqpgxDLQlLGUAROa1khQU44zJx1PNDOECzuFUXkRTJ9a
5QIDAQAB
-----END PUBLIC KEY-----"""

/** 安全演示：脱敏 / 摘要（纯 Kotlin）/ AES / RSA（原生） */
@Page(Pages.DEMO_SECURITY)
internal class SecurityDemoPage : AppPage() {
    @Composable
    override fun Content() {
        val crypto = graph.core.crypto
        var text by remember { mutableStateOf("手机13812345678 身份证440301199001011234") }
        var out by remember { mutableStateOf("") }
        val key = remember { crypto.generateAesKey() }

        fun AppResult<String>.text() = when (this) {
            is AppResult.Success -> value
            is AppResult.Failure -> "失败：${error.userMessage}"
        }

        DemoScaffold("脱敏与加解密", topInset, bottomInset) {
            section("脱敏（Masker，日志自动脱敏）") {
                InfoRow("手机号", Masker.phone("13812345678"))
                InfoRow("身份证", Masker.idCard("440301199001011234"))
                InfoRow("银行卡", Masker.bankCard("6222021234561234"))
                InfoRow("姓名", Masker.name("张三丰"))
                InfoRow("车牌", Masker.plate("粤B12345"))
                InfoRow("VIN", Masker.vin("LSVAB1234CD567890"))
                AppTextField(text, { text = it }, "输入任意文本", Modifier.fillMaxWidth())
                AppButton("自动识别脱敏 maskText", Modifier.fillMaxWidth()) { out = Masker.maskText(text) }
            }
            section("摘要（纯 Kotlin）") {
                AppButton("MD5 / SHA-256 / HMAC", Modifier.fillMaxWidth(), variant = ButtonVariant.Secondary) {
                    out = "md5: ${Digest.md5Hex(text)}\nsha256: ${Digest.sha256Hex(text)}\nhmac: ${Digest.hmacSha256Hex("secret", text)}"
                }
            }
            section("AES / RSA（原生）") {
                AppButton("AES-GCM 加密并解密", Modifier.fillMaxWidth()) {
                    val enc = crypto.aesGcmEncrypt(text, key)
                    val dec = enc.flatMap { crypto.aesGcmDecrypt(it, key) }
                    out = "密文：${enc.text()}\n解密：${dec.text()}"
                }
                AppButton("RSA 公钥加密", Modifier.fillMaxWidth(), variant = ButtonVariant.Secondary) {
                    out = "密文：" + crypto.rsaEncrypt(text.take(100), DEMO_RSA_PUBLIC_KEY).text()
                }
                AppButton("16 字节随机数", Modifier.fillMaxWidth(), variant = ButtonVariant.Secondary) {
                    out = com.carai.app.core.util.Codec.hex(crypto.randomBytes(16))
                }
            }
            section("结果") { Output(out) }
        }
    }
}
