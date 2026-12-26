package com.carai.app.ui.me

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.carai.app.core.i18n.tr
import com.carai.app.core.mask.Masker
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.flatMap
import com.carai.app.core.result.onFailure
import com.carai.app.core.result.onSuccess
import com.carai.app.domain.session.User
import com.carai.app.domain.upload.UploadScene
import com.carai.app.domain.user.UpdateProfileUseCase
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.pickPhotos
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.Avatar
import com.carai.app.uikit.components.CellGroup
import com.carai.app.uikit.components.ListItem
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.PromptSpec
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.util.rememberSafeScope
import com.carai.app.uikit.window.readablePadding
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page
import kotlinx.coroutines.launch

/** 个人资料：改头像、昵称。改完登录态里的用户信息跟着更新，各页面自动刷新 */
@Page(Pages.PROFILE)
internal class ProfilePage : AppPage() {
    @Composable
    override fun Content() {
        val session by graph.sessionManager.state.collectAsState()
        val overlay = LocalOverlay.current
        val scope = rememberSafeScope()
        val user = session?.user

        fun save(block: suspend () -> AppResult<User>) = scope.launch {
            overlay.withLoading { block() }.onSuccess { overlay.toast(tr("已保存", "Saved")) }.onFailure { overlay.toast(it.userMessage) }
        }
        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(tr("个人资料", "Profile"), topInset)
            LazyColumn(Modifier.weight(1f), contentPadding = readablePadding(top = 16.dp, bottom = (bottomInset + 16).dp)) {
                item {
                    CellGroup {
                        ListItem(tr("头像", "Photo"), trailing = { Avatar(user?.avatar, user?.nickname.orEmpty()) }, onClick = {
                            scope.launch {
                                val path = pickPhotos(graph, overlay, maxCount = 1).firstOrNull() ?: return@launch
                                save { graph.uploadRepository.image(path, UploadScene.AVATAR).flatMap { graph.user.updateProfile(avatar = it) } }
                            }
                        })
                        ListItem(tr("昵称", "Nickname"), user?.nickname.orEmpty(), onClick = {
                            scope.launch {
                                val spec = PromptSpec(tr("修改昵称", "Edit nickname"), initial = user?.nickname.orEmpty(), maxLength = UpdateProfileUseCase.MAX_NICKNAME, validate = UpdateProfileUseCase::nicknameError)
                                overlay.prompt(spec)?.let { save { graph.user.updateProfile(nickname = it) } }
                            }
                        })
                        ListItem(tr("手机号", "Phone"), user?.phone?.let(Masker::phone).orEmpty(), showArrow = false)
                        ListItem(tr("用户 ID", "User ID"), user?.id.orEmpty(), showArrow = false)
                    }
                }
            }
        }
    }
}
