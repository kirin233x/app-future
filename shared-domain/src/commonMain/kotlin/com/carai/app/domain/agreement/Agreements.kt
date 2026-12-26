package com.carai.app.domain.agreement

import com.carai.app.core.i18n.LocalText
import com.carai.app.core.i18n.text
import com.carai.app.core.storage.KeyValueStore
import com.carai.app.core.storage.getObject
import com.carai.app.core.storage.putObject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 一份协议。
 * @param version 内容有实质变化时 +1，用户需要重新同意
 * @param perUser true = 按账号记录（控车、社区）；false = 按设备记录（隐私政策，登录前就要同意）
 * @param content 正文，目前只有中文
 */
data class Agreement(
    val id: String,
    private val titleText: LocalText,
    val version: Int,
    val perUser: Boolean,
    private val summaryText: LocalText,
    val content: String,
) {
    val title: String get() = titleText.value
    val summary: String get() = summaryText.value
}

/** 全部协议。新增协议：在这里加一个 + 页面的 RouteMeta.requires 里加 `AgreementRequired(Agreements.X)`。正文为占位，上线前由法务提供 */
object Agreements {
    val PRIVACY = Agreement(
        id = "privacy", titleText = text(zh = "用户协议与隐私政策", en = "Terms of Use and Privacy Policy"), version = 1, perUser = false,
        summaryText = text(
            zh = "欢迎使用 CarAI。我们会按照《用户协议与隐私政策》收集和使用你的信息，同意后才会开启统计分析等功能。",
            en = "Welcome to CarAI. We collect and use your information as described in the Terms of Use and Privacy Policy. Analytics and similar features start only after you agree.",
        ),
        content = "【占位文本，上线前替换为正式协议】\n\n1. 我们收集的信息：手机号、设备型号、你主动提供的内容。\n2. 使用目的：账号登录、车辆服务、改进产品。\n3. 你可以随时在「设置」中查看本政策并撤回授权。",
    )
    val CAR_CONTROL = Agreement(
        id = "car_control", titleText = text(zh = "远程控车服务协议", en = "Remote Control Agreement"), version = 1, perUser = true,
        summaryText = text(
            zh = "使用远程控车前，请确认你是车辆的所有人或已获得授权，并确保车辆周围环境安全。",
            en = "Before using remote control, make sure you own the vehicle or have permission, and that the area around it is clear.",
        ),
        content = "【占位文本，上线前替换为正式协议】\n\n1. 远程控车依赖车辆网络，指令可能存在延迟。\n2. 操作前请确认车辆周围安全，车内没有人员、宠物滞留。\n3. 请妥善保管账号，因账号外借造成的损失由用户承担。",
    )
    val COMMUNITY = Agreement(
        id = "community", titleText = text(zh = "社区公约", en = "Community Guidelines"), version = 1, perUser = true,
        summaryText = text(
            zh = "发帖、评论和点赞前，请先阅读并同意社区公约。",
            en = "Please read and accept the Community Guidelines before posting, commenting or liking.",
        ),
        content = "【占位文本，上线前替换为正式协议】\n\n1. 友善交流，不发布违法、侵权、广告内容。\n2. 发布图片前请遮挡车牌、人脸等个人信息。",
    )

    val all = listOf(PRIVACY, CAR_CONTROL, COMMUNITY)
    fun of(id: String): Agreement? = all.firstOrNull { it.id == id }
}

/** 协议同意状态（单一数据源，持久化在 KV）。[userId] 取当前登录用户，按账号记录的协议未登录时视为未同意 */
class AgreementManager(private val kv: KeyValueStore, private val userId: () -> String?) {
    private val _accepted = MutableStateFlow(kv.getObject<Set<String>>(KEY).orEmpty())
    /** 已同意记录（内部格式）；UI 用它触发重组，判断请用 [isAccepted] */
    val accepted: StateFlow<Set<String>> = _accepted.asStateFlow()

    private var listeners: List<(Agreement, Boolean) -> Unit> = emptyList()

    /** 同意（true）/ 撤回（false）时回调，如隐私协议控制埋点开关 */
    fun addListener(listener: (Agreement, Boolean) -> Unit) { listeners = listeners + listener }

    fun isAccepted(agreement: Agreement): Boolean = prefix(agreement)?.let { "$it${agreement.version}" in _accepted.value } ?: false

    /** 按账号记录的协议在未登录时无法同意，返回 false */
    fun accept(agreement: Agreement): Boolean {
        val p = prefix(agreement) ?: return false
        save(_accepted.value.filterNot { it.startsWith(p) }.toSet() + "$p${agreement.version}")
        listeners.forEach { it(agreement, true) }
        return true
    }

    fun revoke(agreement: Agreement) {
        val p = prefix(agreement) ?: return
        save(_accepted.value.filterNot { it.startsWith(p) }.toSet())
        listeners.forEach { it(agreement, false) }
    }

    private fun save(value: Set<String>) {
        kv.putObject(KEY, value)
        _accepted.value = value
    }

    private fun prefix(a: Agreement): String? = if (a.perUser) userId()?.let { "${a.id}@$it:v" } else "${a.id}:v"

    private companion object {
        const val KEY = "accepted_agreements"
    }
}
