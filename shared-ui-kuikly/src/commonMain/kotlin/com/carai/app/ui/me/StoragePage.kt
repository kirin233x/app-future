package com.carai.app.ui.me

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carai.app.core.i18n.i18n
import com.carai.app.core.result.onFailure
import com.carai.app.core.result.onSuccess
import com.carai.app.core.storage.StorageKind
import com.carai.app.core.storage.StorageUsage
import com.carai.app.core.util.Formats
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.common.HintText
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.AppCard
import com.carai.app.uikit.components.AppCheckbox
import com.carai.app.uikit.components.AppTopBar
import com.carai.app.uikit.components.BottomActionBar
import com.carai.app.uikit.components.CellGroup
import com.carai.app.uikit.components.ListItem
import com.carai.app.uikit.components.LocalOverlay
import com.carai.app.uikit.components.ProportionBar
import com.carai.app.uikit.components.ProportionPart
import com.carai.app.uikit.components.StateView
import com.carai.app.uikit.components.rememberResource
import com.carai.app.uikit.theme.AppColors
import com.carai.app.uikit.theme.AppDimens
import com.carai.app.uikit.theme.AppFonts
import com.carai.app.uikit.util.rememberSafeScope
import com.carai.app.uikit.window.readablePadding
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.fillMaxSize
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page
import kotlinx.coroutines.launch

/** 存储空间：各类内容占用多少，勾选后清理 */
@Page(Pages.STORAGE)
internal class StoragePage : AppPage() {
    @Composable
    override fun Content() {
        val overlay = LocalOverlay.current
        val scope = rememberSafeScope()
        val usage = rememberResource { graph.core.storage.usage() }
        // 默认勾选清理后没什么影响的；数据缓存清了断网时就看不到内容，日志留着反馈时用
        var selected by remember { mutableStateOf(setOf(StorageKind.IMAGE, StorageKind.WEB, StorageKind.TEMP)) }

        fun clean(bytes: Long) {
            scope.launch {
                overlay.withLoading { graph.core.storage.clear(selected) }
                    .onSuccess { overlay.toastSuccess(i18n("me_storage_cleaned", Formats.fileSize(bytes))) }
                    .onFailure { overlay.toast(it.userMessage) }
                usage.reload()
            }
        }

        Column(Modifier.fillMaxSize().background(AppColors.pageBg)) {
            AppTopBar(i18n("me_storage"), topInset)
            StateView(usage.loadState, Modifier.weight(1f), onRetry = { usage.reload() }) {
                val value = usage.value ?: return@StateView
                val bytes = value.of(selected)
                Column(Modifier.weight(1f)) {
                    LazyColumn(Modifier.weight(1f), contentPadding = readablePadding(top = 12.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                        item(key = "summary") { Summary(value) }
                        item(key = "kinds") {
                            CellGroup {
                                StorageKind.entries.forEach { kind ->
                                    KindRow(kind, value.sizes[kind] ?: 0, kind in selected) { selected = if (kind in selected) selected - kind else selected + kind }
                                }
                            }
                        }
                    }
                    BottomActionBar(bottomInset) {
                        AppButton(i18n("me_storage_clean", Formats.fileSize(bytes)), Modifier.fillMaxWidth(), enabled = bytes > 0) { clean(bytes) }
                    }
                }
            }
        }
    }

    @Composable
    private fun Summary(usage: StorageUsage) {
        val parts = StorageKind.entries.filter { (usage.sizes[it] ?: 0) > 0 }.map { ProportionPart(it.title(), usage.sizes.getValue(it).toFloat(), it.color()) }
        AppCard {
            Column(verticalArrangement = Arrangement.spacedBy(AppDimens.space3)) {
                HintText(i18n("me_storage_app"))
                Text(Formats.fileSize(usage.appBytes), style = TextStyle(fontSize = AppFonts.display, color = AppColors.textPrimary, fontWeight = FontWeight.Bold))
                if (parts.isNotEmpty()) ProportionBar(parts)
                if (usage.totalBytes > 0) HintText(i18n("me_storage_free", Formats.fileSize(usage.freeBytes), Formats.fileSize(usage.totalBytes)))
            }
        }
    }

    @Composable
    private fun KindRow(kind: StorageKind, bytes: Long, checked: Boolean, onToggle: () -> Unit) {
        val size = Formats.fileSize(bytes)
        if (kind.clearable) {
            ListItem(
                kind.title(), size, showArrow = false, subtitle = kind.hint(), onClick = onToggle,
                leading = { AppCheckbox(checked, { onToggle() }) },
            )
        } else {
            ListItem(kind.title(), size, showArrow = false, subtitle = kind.hint())
        }
    }

    private fun StorageKind.title(): String = when (this) {
        StorageKind.IMAGE -> i18n("me_storage_image")
        StorageKind.WEB -> i18n("me_storage_web")
        StorageKind.DATA -> i18n("me_storage_data")
        StorageKind.TEMP -> i18n("me_storage_temp")
        StorageKind.LOG -> i18n("me_storage_log")
        StorageKind.OTHER -> i18n("me_storage_other")
    }

    private fun StorageKind.hint(): String = when (this) {
        StorageKind.IMAGE -> i18n("me_storage_image_hint")
        StorageKind.WEB -> i18n("me_storage_web_hint")
        StorageKind.DATA -> i18n("me_storage_data_hint")
        StorageKind.TEMP -> i18n("me_storage_temp_hint")
        StorageKind.LOG -> i18n("me_storage_log_hint")
        StorageKind.OTHER -> i18n("me_storage_other_hint")
    }

    @Composable
    private fun StorageKind.color(): Color = when (this) {
        StorageKind.IMAGE -> AppColors.brand
        StorageKind.WEB -> AppColors.success
        StorageKind.DATA -> AppColors.warning
        StorageKind.TEMP -> AppColors.danger
        StorageKind.LOG -> AppColors.textSecondary
        StorageKind.OTHER -> AppColors.track
    }
}
