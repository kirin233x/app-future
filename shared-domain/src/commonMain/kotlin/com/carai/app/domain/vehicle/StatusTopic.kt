package com.carai.app.domain.vehicle

import com.carai.app.core.util.Formats

/** 车况里能单独问的内容：「车锁了吗」「胎压多少」。[words] 按顺序认，认出来的字不再给后面的用；新增一项就加一个取值 */
internal enum class StatusTopic(val id: String, private val words: Regex) {
    TIRES("tires", Regex("胎压|轮胎|车胎")),
    TRUNK("trunk", Regex("后备[箱厢]门?|尾门|尾箱")),
    WINDOWS("windows", Regex("车窗|窗户|窗子|窗")),
    AC("ac", Regex("空调")),
    CABIN("cabin", Regex("车[里内]面?.{0,4}(?:温度|多少度|几度|热|冷)|车内温度")),
    CHARGING("charging", Regex("充满|充电|充好|充到|充完|还要充")),
    RANGE("range", Regex("续航|还能[跑开]|里程还")),
    ODOMETER("odometer", Regex("总里程|里程|[跑开]了多少")),
    DOORS("doors", Regex("车门|门|锁")),
    BATTERY("battery", Regex("电量|多少电|剩.{0,3}电|没电"));

    fun answer(s: VehicleStatus): String = when (this) {
        TIRES -> when {
            s.tires.isEmpty() -> "暂时没有胎压数据"
            // 问的可能是某一个轮胎，每个都报数，异常的在前面
            else -> s.tires.groupBy { it.normal }.toList().sortedBy { it.first }.joinToString("；") { (normal, tires) ->
                (if (normal) "胎压正常：" else "胎压异常：") + tires.joinToString("、") { "${it.position} ${it.kpa}" } + " kPa"
            }
        }
        TRUNK -> if (s.trunkOpen) "后备箱没有关" else "后备箱已经关了"
        WINDOWS -> if (s.windowsOpen) "车窗没有关" else "车窗已经关了"
        AC -> if (s.acOn) "空调开着，设定 ${Formats.temperature(s.acTargetCelsius)}" else "空调没有开"
        CABIN -> "车里现在 ${Formats.temperature(s.cabinCelsius)}"
        CHARGING -> if (s.charging) "正在充电，电量 ${s.batteryPercent}%，约 ${s.chargeMinutesLeft} 分钟充满" else "现在没有在充电，电量 ${s.batteryPercent}%"
        RANGE -> "还能跑大约 ${Formats.number(s.rangeKm, 0)} 公里"
        ODOMETER -> "总里程 ${Formats.number(s.odometerKm, 0)} 公里"
        // 车辆只上报有没有上锁，不能说「门关好了」
        DOORS -> if (s.locked) "车门已经上锁" else "车门没有上锁"
        BATTERY -> "电量还有 ${s.batteryPercent}%"
    }

    companion object {
        /** 一句话可以问好几样：「车窗和后备箱关了吗」 */
        fun find(sentence: String): String? {
            var rest = sentence
            return entries.filter { t -> t.words.containsMatchIn(rest).also { if (it) rest = t.words.replace(rest, " ") } }.joinToString(",") { it.id }.ifEmpty { null }
        }

        fun parse(ids: String?): List<StatusTopic> = ids.orEmpty().split(',').mapNotNull { id -> entries.find { it.id == id.trim() } }.distinct()
    }
}
