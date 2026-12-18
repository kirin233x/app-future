package com.carai.app.ui.pages

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.carai.app.core.result.onFailure
import com.carai.app.core.result.onSuccess
import com.carai.app.domain.AppGraph
import com.carai.app.domain.api.MockApi
import com.carai.app.ui.base.AppPage
import com.carai.app.core.json.parseJsonOrNull
import com.carai.app.core.json.toKotlin
import kotlinx.serialization.json.JsonObject
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppTextField
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppFonts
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
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 短信验证码登录：演示 UseCase + 表单校验 + 倒计时 + 错误提示。
 * 由登录拦截器跳来时带 `redirect` / `redirectParams`，登录成功后关闭本页并打开原目标页。
 */
@Page(Pages.LOGIN)
internal class LoginPage : AppPage() {
    @Composable
    override fun Content() {
        val redirect = params.optString("redirect")
        val redirectParams = params.optString("redirectParams")
        LoginScreen(graph, topInset) {
            Router.back()
            if (redirect.isNotBlank()) {
                @Suppress("UNCHECKED_CAST")
                val p = (parseJsonOrNull(redirectParams) as? JsonObject)?.toKotlin() as? Map<String, Any?> ?: emptyMap()
                Router.open(redirect, p)
            }
        }
    }
}

@Composable
private fun LoginScreen(graph: AppGraph, topInset: Float, onLoggedIn: () -> Unit) {
    val scope = rememberCoroutineScope()
    var phone by remember { mutableStateOf(graph.settings.lastPhone.orEmpty()) }
    var code by remember { mutableStateOf("") }
    var countdown by remember { mutableStateOf(0) }
    var sending by remember { mutableStateOf(false) }
    var loggingIn by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize().background(AppColors.cardBg)) {
        AppTopBar("登录", topInset)
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("手机号登录", style = TextStyle(fontSize = AppFonts.title, color = AppColors.textPrimary))
            AppTextField(phone, { phone = it.filter(Char::isDigit) }, "请输入手机号", Modifier.fillMaxWidth(), maxLength = 11)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AppTextField(code, { code = it.filter(Char::isDigit) }, "验证码", Modifier.weight(1f), maxLength = 6)
                AppButton(
                    if (countdown > 0) "${countdown}s" else "获取验证码",
                    Modifier.width(120.dp),
                    enabled = countdown == 0,
                    loading = sending,
                    secondary = true,
                ) {
                    scope.launch {
                        sending = true
                        graph.sendSmsCode(phone)
                            .onSuccess {
                                message = if (graph.config.useMockApi) "Mock 环境验证码：${MockApi.MOCK_SMS_CODE}" else "验证码已发送"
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
            AppButton("登录", Modifier.fillMaxWidth(), enabled = phone.length == 11 && code.length == 6, loading = loggingIn) {
                scope.launch {
                    loggingIn = true
                    graph.login(phone, code)
                        .onSuccess {
                            graph.settings.lastPhone = phone
                            onLoggedIn()
                        }
                        .onFailure { message = it.userMessage }
                    loggingIn = false
                }
            }
        }
    }
}
