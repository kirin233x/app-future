package com.carai.app.ui.pages

import com.carai.app.uikit.motion.rememberShake
import com.carai.app.core.platform.HapticType
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.result.onFailure
import com.carai.app.core.result.onSuccess
import com.carai.app.domain.AppGraph
import com.carai.app.domain.api.MockApi
import com.carai.app.ui.base.AppPage
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.AppTextField
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.i18n.UiStrings
import com.carai.app.uikit.i18n.current
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.rememberSafeScope
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.input.KeyboardType
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 短信验证码登录：演示 UseCase + 表单校验 + 倒计时 + 错误提示。
 * 作为 LoginRequired 的「前置条件页」：登录成功后 [finishAndResume] 继续打开原目标页。
 */
@Page(Pages.LOGIN)
internal class LoginPage : AppPage() {
    @Composable
    override fun Content() {
        LoginScreen(graph, topInset) { finishAndResume() }
    }
}

@Composable
private fun LoginScreen(graph: AppGraph, topInset: Float, onLoggedIn: () -> Unit) {
    val scope = rememberSafeScope("login")
    val s = LoginTexts.current()
    val ui = UiStrings.current
    var phone by remember { mutableStateOf(graph.settings.lastPhone.orEmpty()) }
    var code by remember { mutableStateOf("") }
    var countdown by remember { mutableStateOf(0) }
    var sending by remember { mutableStateOf(false) }
    var loggingIn by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val shake = rememberShake()

    Column(Modifier.fillMaxSize().background(AppColors.cardBg)) {
        AppTopBar(s.signIn, topInset)
        Column(Modifier.align(Alignment.CenterHorizontally).widthIn(max = 440.dp).fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(s.title, style = TextStyle(fontSize = AppFonts.title, color = AppColors.textPrimary))
            AppTextField(phone, { phone = it.filter(Char::isDigit) }, s.phoneHint, Modifier.fillMaxWidth(), maxLength = 11, keyboardType = KeyboardType.Phone)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AppTextField(code, { code = it.filter(Char::isDigit) }, s.codeHint, Modifier.weight(1f).then(shake.modifier), maxLength = 6, keyboardType = KeyboardType.Number)
                AppButton(
                    if (countdown > 0) "${countdown}s" else ui.getCode,
                    Modifier.width(120.dp * AppFonts.scale),
                    enabled = countdown == 0,
                    loading = sending,
                    variant = ButtonVariant.Secondary,
                ) {
                    scope.launch {
                        sending = true
                        graph.sendSmsCode(phone)
                            .onSuccess {
                                message = if (graph.config.useMockApi) s.mockCode(MockApi.MOCK_SMS_CODE) else s.codeSent
                                countdown = 60
                            }
                            .onFailure { message = it.userMessage }
                        sending = false
                        while (countdown > 0) {
                            delay(1000)
                            countdown -= 1
                        }
                    }
                }
            }
            message?.let { Text(it, style = TextStyle(fontSize = AppFonts.caption, color = AppColors.textSecondary)) }
            AppButton(s.signIn, Modifier.fillMaxWidth(), enabled = phone.length == 11 && code.length == 6, loading = loggingIn) {
                scope.launch {
                    loggingIn = true
                    graph.login(phone, code)
                        .onSuccess {
                            graph.settings.lastPhone = phone
                            onLoggedIn()
                        }
                        .onFailure {
                            message = it.userMessage
                            graph.core.system.vibrate(HapticType.ERROR)
                            shake.shake()
                        }
                    loggingIn = false
                }
            }
        }
    }
}
