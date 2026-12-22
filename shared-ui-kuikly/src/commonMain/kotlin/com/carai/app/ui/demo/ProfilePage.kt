package com.carai.app.ui.demo

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.carai.app.core.mask.Masker
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.InfoRow
import com.tencent.kuikly.core.annotations.Page

/** 需要登录的页面示例：路由表里 requires = setOf(LoginRequired)，未登录会被拦截到登录页 */
@Page(Pages.PROFILE)
internal class ProfilePage : AppPage() {
    @Composable
    override fun Content() {
        val session by graph.sessionManager.state.collectAsState()
        DemoScaffold("个人资料", topInset, bottomInset) {
            section("资料") {
                val u = session?.user
                InfoRow("用户 ID", u?.id ?: "-")
                InfoRow("昵称", u?.nickname ?: "-")
                InfoRow("手机号", u?.phone?.let(Masker::phone) ?: "-")
            }
        }
    }
}
