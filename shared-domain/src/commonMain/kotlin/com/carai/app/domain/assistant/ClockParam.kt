package com.carai.app.domain.assistant

import com.carai.app.domain.assistant.understand.SpokenTime

/** 必填的钟点参数，取值用 [SpokenTime] 解析。[what] 是「从几点开始」这样的说法，用来反问和提示；[replies] 是可以直接点的常用时间；[start] = 每天重复的开始时间；[clean] 解析前先去掉的内容，如「工作日」 */
fun clockParam(name: String, what: String, replies: List<String>, start: Boolean = false, clean: (String) -> String = { it }) = FunctionParam(
    name, "$what，如 22:00", required = true, ask = "$what？", replies = replies,
    isAnswer = { clockOf(clean(it), start) != null }, problem = { if (clockOf(clean(it), start) == null) "没听清$what，可以说「晚上十点」或「22:00」" else null },
)

private fun clockOf(said: String, start: Boolean) = if (start) SpokenTime.parseDaily(said) else SpokenTime.parse(said)

/** 一天中的起止分钟 → 「22:00 到第二天 07:00」 */
fun clockRangeText(start: Int, end: Int): String = "${clock(start)} 到${if (end <= start) "第二天" else ""} ${clock(end)}"

private fun clock(minute: Int) = "${(minute / 60).toString().padStart(2, '0')}:${(minute % 60).toString().padStart(2, '0')}"
