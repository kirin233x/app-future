package com.carai.app.domain.agreement

import com.carai.app.core.i18n.i18n
import com.carai.app.core.storage.AccountStores
import com.carai.app.core.storage.KeyValueStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * 一份协议。
 * @param version 内容有实质变化时 +1，用户需要重新同意
 * @param perUser true = 按账号记录（控车、社区）；false = 按设备记录（隐私政策，登录前就要同意）
 * @param content 正文，目前只有中文
 */
data class Agreement(
    val id: String,
    private val titleTextId: String,
    val version: Int,
    val perUser: Boolean,
    private val summaryTextId: String,
    val content: String,
) {
    val title: String get() = i18n(titleTextId)
    val summary: String get() = i18n(summaryTextId)
}

/** 全部协议。新增协议：在这里加一个 + 页面的 RouteMeta.requires 里加 `AgreementRequired(Agreements.X)`。正文为占位，上线前由法务提供 */
object Agreements {
    val PRIVACY = Agreement(
        id = "privacy", titleTextId = "agreement_privacy_title", version = 1, perUser = false,
        summaryTextId = "agreement_privacy_summary",
        content = "【占位文本，上线前替换为正式协议】\n\n1. 我们收集的信息：手机号、设备型号、你主动提供的内容。\n2. 使用目的：账号登录、车辆服务、改进产品。\n3. 你可以随时在「设置」中查看本政策并撤回授权。",
    )
    val CAR_CONTROL = Agreement(
        id = "car_control", titleTextId = "agreement_car_control_title", version = 1, perUser = true,
        summaryTextId = "agreement_car_control_summary",
        content = "【占位文本，上线前替换为正式协议】\n\n1. 远程控车依赖车辆网络，指令可能存在延迟。\n2. 操作前请确认车辆周围安全，车内没有人员、宠物滞留。\n3. 请妥善保管账号，因账号外借造成的损失由用户承担。",
    )
    val COMMUNITY = Agreement(
        id = "community", titleTextId = "agreement_community_title", version = 1, perUser = true,
        summaryTextId = "agreement_community_summary",
        content = "【占位文本，上线前替换为正式协议】\n\n1. 友善交流，不发布违法、侵权、广告内容。\n2. 发布图片前请遮挡车牌、人脸等个人信息。",
    )

    val all = listOf(PRIVACY, CAR_CONTROL, COMMUNITY)
    fun of(id: String): Agreement? = all.firstOrNull { it.id == id }
}

/** 协议同意状态（单一数据源）。按账号记录的存在 [accounts] 里，未登录时视为未同意；按设备记录的存在 [device] 里 */
class AgreementManager(private val device: KeyValueStore, private val accounts: AccountStores) {
    private val _changes = MutableStateFlow(0)
    /** 同意或撤回了就变，界面用它触发重组，判断用 [isAccepted] */
    val changes: StateFlow<Int> = _changes.asStateFlow()

    private var listeners: List<(Agreement, Boolean) -> Unit> = emptyList()

    /** 同意（true）/ 撤回（false）时回调，如隐私协议控制埋点开关 */
    fun addListener(listener: (Agreement, Boolean) -> Unit) { listeners = listeners + listener }

    fun isAccepted(agreement: Agreement): Boolean = store(agreement)?.getInt(key(agreement)) == agreement.version

    /** 按账号记录的协议在未登录时无法同意，返回 false */
    fun accept(agreement: Agreement): Boolean {
        val kv = store(agreement) ?: return false
        kv.putInt(key(agreement), agreement.version)
        changed(agreement, true)
        return true
    }

    fun revoke(agreement: Agreement) {
        val kv = store(agreement) ?: return
        kv.remove(key(agreement))
        changed(agreement, false)
    }

    private fun changed(agreement: Agreement, accepted: Boolean) {
        _changes.update { it + 1 }
        listeners.forEach { it(agreement, accepted) }
    }

    private fun store(a: Agreement): KeyValueStore? = if (a.perUser) accounts.userId?.let(accounts::of) else device

    /** 存的是同意了第几版 */
    private fun key(a: Agreement) = "agreement.${a.id}"
}
