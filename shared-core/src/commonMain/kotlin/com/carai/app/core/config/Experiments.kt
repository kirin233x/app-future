package com.carai.app.core.config

import com.carai.app.core.crypto.Digest
import com.carai.app.core.json.AppJson
import com.carai.app.core.platform.DeviceInfo
import com.carai.app.core.time.AppClock
import com.carai.app.core.tracker.Tracker
import com.carai.app.core.update.Versions
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.transformLatest
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray

/** 代码里登记的实验。[variants] 是这个版本认识的方案名，第一个是默认方案：没进实验、实验关闭、配置有错都用它 */
class Experiment(val id: String, val variants: List<String>) {
    val default: String get() = variants.first()
}

/**
 * 服务端下发的一个实验，见 docs/modules/config.md「实验」。
 * @param layer 同一层的实验互斥：各占 [from]..[to] 的一段，不重叠就不会同时进两个
 * @param variants 方案名 → 占百分之几，加起来不超过 100，剩下的不进实验
 */
@Serializable
data class ExperimentRule(
    val id: String,
    val variants: Map<String, Int>,
    val layer: String = "",
    val from: Int = 0,
    val to: Int = 100,
    val platforms: List<String> = emptyList(),
    val minVersion: String = "",
    val maxVersion: String = "",
    val startMs: Long = 0,
    val endMs: Long = 0,
) {
    internal val isValid get() = id.isNotEmpty() && from in 0..100 && to in from..100 && variants.isNotEmpty() && variants.values.all { it in 0..100 } && variants.values.sum() <= 100

    companion object {
        /** 一条写错只丢这一条，不影响其他实验 */
        val KEY = ConfigKey("experiments", emptyList<ExperimentRule>()) { json ->
            (json as? JsonArray)?.mapNotNull { runCatching { AppJson.decodeFromJsonElement(serializer(), it) }.getOrNull()?.takeIf(ExperimentRule::isValid) }
        }
    }
}

/** 某一刻算出来的分组。界面照它显示，曝光也报它：等到上报时再算，可能已经换了账号、换了配置或者过期了 */
data class Assignment(
    val experiment: Experiment,
    val variant: String,
    /** 按谁分的：用户 id 或 deviceId */
    internal val unit: String,
    /** 真的进了实验。用默认方案、指定方案时为 false，不算实验数据 */
    internal val tracked: Boolean,
)

/**
 * 灰度实验（`graph.experiments`）。**怎么分由服务端定，客户端按固定算法算自己在哪一组**：同一个账号每次都一样，不用存；
 * 没登录按设备算，换账号重新算。拿不到配置、配置写错、版本不符、已经结束，都用默认方案。
 * 只能用来换样式、文案、排序，不能用来关掉登录、授权、二次确认等安全校验。
 * ```
 * val layout by rememberExperiment(graph, AppExperiments.COMMUNITY_LAYOUT)
 * if (layout.variant == "grid") …
 * // 用户真的看到了才上报，报的是正显示着的这一个
 * graph.experiments.exposed(layout)
 * ```
 * 到了开始、结束时间会自己重新算，不用等配置变化；回到前台也重新算一次。
 */
class Experiments(
    private val config: RemoteConfig,
    private val device: DeviceInfo,
    private val clock: AppClock,
    private val tracker: Tracker,
    private val account: Flow<String?>,
    private val foreground: Flow<Boolean> = flowOf(true),
    private val userId: () -> String?,
) {
    private val reported = HashSet<String>()

    operator fun get(experiment: Experiment): String = current(experiment).variant

    /** 现在的分组 */
    fun current(experiment: Experiment): Assignment {
        val forced = forced(experiment)
        val assigned = if (forced == null) assigned(experiment) else null
        return Assignment(experiment, forced ?: assigned ?: experiment.default, unit(), assigned != null)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun flow(experiment: Experiment): Flow<Assignment> = combine(config.values, account, foreground) { _, _, _ -> }.transformLatest {
        while (true) {
            emit(current(experiment))
            delay(untilNextChange(experiment) ?: break)
        }
    }.distinctUntilChanged()

    /**
     * 用户看到了 [shown] 这个方案的内容。没进实验的不报；同一账号、同一方案一次启动只报一次。
     * 看到之后、上报之前换了账号的不报：埋点会记到新账号头上。
     */
    fun exposed(shown: Assignment) {
        if (!shown.tracked || shown.unit != unit()) return
        if (reported.add("${shown.unit}/${shown.experiment.id}/${shown.variant}")) tracker.track("experiment_exposure", mapOf("id" to shown.experiment.id, "variant" to shown.variant))
    }

    /**
     * 多久以后分组可能因为时间到了而变化，没有就是 null。
     * 最长 [MAX_WAIT_MS] 核对一次：系统休眠、校准时间之后，等待的长短会不准
     */
    private fun untilNextChange(experiment: Experiment): Long? {
        val rule = config[ExperimentRule.KEY].firstOrNull { it.id == experiment.id } ?: return null
        val now = clock.nowMillis()
        return listOf(rule.startMs, rule.endMs).filter { it > now }.minOrNull()?.let { (it - now).coerceAtMost(MAX_WAIT_MS) }
    }

    /** 指定方案：调试面板用；服务端下发 `exp.<实验 id>` 可以让所有人用同一个方案（全量、紧急关停） */
    private fun forced(experiment: Experiment): String? = config[forceKey(experiment)].takeIf { it in experiment.variants }

    private fun assigned(experiment: Experiment): String? {
        val rule = config[ExperimentRule.KEY].firstOrNull { it.id == experiment.id }?.takeIf(::matches) ?: return null
        if (bucket(rule.layer.ifEmpty { rule.id }) !in rule.from until rule.to) return null
        // 按名称排序，服务端调整字段顺序不会让用户换组
        var end = 0
        val inGroup = bucket("${rule.id}/variant")
        val variant = rule.variants.entries.sortedBy { it.key }.firstOrNull { end += it.value; inGroup < end }?.key
        return variant?.takeIf { it in experiment.variants }
    }

    private fun matches(rule: ExperimentRule): Boolean {
        val now = clock.nowMillis()
        return (rule.startMs == 0L || now >= rule.startMs) && (rule.endMs == 0L || now < rule.endMs) &&
            (rule.platforms.isEmpty() || device.platform.name.lowercase() in rule.platforms) &&
            (rule.minVersion.isEmpty() || Versions.compare(device.appVersion, rule.minVersion) >= 0) &&
            (rule.maxVersion.isEmpty() || Versions.compare(device.appVersion, rule.maxVersion) <= 0)
    }

    /** 0..99。算法和服务端约定好，不能改，改了所有人都会换组 */
    private fun bucket(salt: String): Int {
        val hash = Digest.md5("$salt:${unit()}".encodeToByteArray())
        return (((hash[0].toInt() and 0xff) shl 16) or ((hash[1].toInt() and 0xff) shl 8) or (hash[2].toInt() and 0xff)) % 100
    }

    private fun unit() = userId() ?: device.deviceId

    companion object {
        private const val MAX_WAIT_MS = 3_600_000L

        fun forceKey(experiment: Experiment) = ConfigKey.string("exp.${experiment.id}", "")
    }
}
