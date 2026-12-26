package com.carai.app.ui.demo

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import com.carai.app.uikit.util.rememberSafeScope
import androidx.compose.runtime.setValue
import com.carai.app.core.location.CoordType
import com.carai.app.core.location.LocationOptions
import com.carai.app.core.permission.Permission
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.util.format
import com.carai.app.ui.base.AppPage
import com.carai.app.ui.router.Pages
import com.carai.app.uikit.components.AppButton
import com.carai.app.uikit.components.ButtonVariant
import com.carai.app.uikit.components.InfoRow
import com.carai.app.uikit.components.LocalOverlay
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.core.annotations.Page
import kotlinx.coroutines.launch

/** 设备能力演示：权限 / 定位 / 埋点 / 系统 */
@Page(Pages.DEMO_DEVICE)
internal class DeviceDemoPage : AppPage() {
    @Composable
    override fun Content() {
        val core = graph.core
        val scope = rememberSafeScope()
        val overlay = LocalOverlay.current
        var statuses by remember { mutableStateOf("") }
        var out by remember { mutableStateOf("") }

        DemoScaffold("权限 / 定位 / 埋点", topInset, bottomInset) {
            section("权限（PermissionManager）") {
                AppButton("查询全部权限状态", Modifier.fillMaxWidth(), variant = ButtonVariant.Secondary) {
                    scope.launch {
                        statuses = Permission.entries.map { it to core.permissions.status(it) }.joinToString("\n") { "${it.first.label}：${it.second.id}" }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(Permission.CAMERA, Permission.MICROPHONE, Permission.PHOTOS, Permission.NOTIFICATIONS).forEach { p ->
                        AppButton(p.label, Modifier.weight(1f), variant = ButtonVariant.Secondary) {
                            scope.launch {
                                when (val r = core.permissions.require(p)) {
                                    is AppResult.Success -> overlay.toast("${p.label}已授权")
                                    is AppResult.Failure -> {
                                        val e = r.error
                                        if (e is AppError.PermissionDenied && e.permanent &&
                                            overlay.confirm("${p.label}权限已关闭", "请到系统设置中开启", confirmText = "去设置")
                                        ) core.permissions.openAppSettings()
                                        else overlay.toast(e.userMessage)
                                    }
                                }
                            }
                        }
                    }
                }
                Output(statuses)
            }
            section("定位（LocationService）") {
                AppButton("获取当前位置（GCJ-02）", Modifier.fillMaxWidth()) {
                    scope.launch {
                        out = overlay.withLoading("定位中") {
                            when (val r = core.location.current(LocationOptions(coordType = CoordType.GCJ02))) {
                                is AppResult.Success -> r.value.let {
                                    "纬度 ${it.latitude.format(6)}\n经度 ${it.longitude.format(6)}\n精度 ${it.accuracy.format(0)} 米\n坐标系 ${it.coordType}"
                                }
                                is AppResult.Failure -> "失败：${r.error.userMessage}"
                            }
                        }
                    }
                }
            }
            section("埋点（Tracker → 原生 TrackerAdapter）") {
                AppButton("上报点击事件 demo_click", Modifier.fillMaxWidth(), variant = ButtonVariant.Secondary) {
                    core.tracker.click("demo_click", mapOf("from" to "device_demo"))
                    overlay.toast("已上报，可在调试面板 / 原生日志查看")
                }
            }
            section("系统") {
                InfoRow("平台", core.device.platformName + " " + core.device.osVersion)
                InfoRow("机型", core.device.deviceModel.ifBlank { "-" })
                InfoRow("品牌 / 渠道", "${core.device.brand.ifBlank { "-" }} / ${core.device.channel.ifBlank { "-" }}")
                InfoRow("构建号", core.device.versionCode.toString())
                InfoRow("安装标识", core.device.deviceId)
                InfoRow("User-Agent", core.device.userAgent)
                InfoRow("系统深色", if (core.device.systemDarkMode) "是" else "否")
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppButton("复制设备信息", Modifier.weight(1f), variant = ButtonVariant.Secondary) {
                        core.system.copyToClipboard(core.device.toString())
                        overlay.toast("已复制")
                    }
                    AppButton("打开系统设置", Modifier.weight(1f), variant = ButtonVariant.Secondary) { core.system.openAppSettings() }
                }
            }
            section("结果") { Output(out) }
        }
    }
}
