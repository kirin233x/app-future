package com.carai.app.ui.me

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.carai.app.core.theme.ThemeMode
import com.carai.app.domain.agreement.Agreements
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.CellGroup
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.ListItem
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.SegmentedControl
import com.carai.app.uikit.icons.AppIcons
import com.carai.app.uikit.router.Router
import com.carai.app.uikit.theme.AppColors
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.PaddingValues
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page
import kotlinx.coroutines.launch

/** 设置：主题、协议、缓存、退出登录 */
@Page(Pages.SETTINGS)
internal class SettingsPage : AppPage() {
    @Composable
    override fun Content() {
        val overlay = LocalOverlay.current
        val scope = rememberCoroutineScope()
        val mode by graph.core.theme.mode.collectAsState()
        val session by graph.sessionManager.state.collectAsState()
        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar("设置", topInset)
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = (bottomInset + 16).dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                item {
                    CellGroup("外观") {
                        SegmentedControl(ThemeMode.entries.map { it.label }, ThemeMode.entries.indexOf(mode), Modifier.fillMaxWidth().padding(vertical = 12.dp)) { graph.core.theme.setMode(ThemeMode.entries[it]) }
                    }
                }
                item {
                    CellGroup("协议与隐私") {
                        Agreements.all.forEach { a ->
                            ListItem(a.title, icon = AppIcons.FILE, onClick = { Router.push(Pages.AGREEMENT, mapOf("id" to a.id, "view" to 1)) })
                        }
                        ListItem("撤回隐私授权", icon = AppIcons.SHIELD, onClick = {
                            scope.launch {
                                if (overlay.confirm("撤回隐私授权？", "撤回后将停止统计分析，再次使用需要重新同意", confirmText = "撤回", destructive = true)) {
                                    graph.agreements.revoke(Agreements.PRIVACY)
                                    Router.back()
                                }
                            }
                        })
                    }
                }
                item {
                    CellGroup("通用") {
                        ListItem("系统权限设置", icon = AppIcons.SETTINGS, onClick = { graph.core.system.openAppSettings() })
                        ListItem("清除缓存", icon = AppIcons.DELETE, onClick = { graph.core.cache.clear(); overlay.toast("已清除") })
                        ListItem("版本", graph.core.device.appVersion.ifEmpty { "-" }, icon = AppIcons.INFO)
                    }
                }
                if (session != null) item {
                    AppButton("退出登录", Modifier.fillMaxWidth(), variant = ButtonVariant.Danger) {
                        scope.launch {
                            if (overlay.confirm("确定退出登录？", destructive = true, confirmText = "退出")) {
                                graph.logout()
                                Router.back()
                            }
                        }
                    }
                }
            }
        }
    }
}
