package com.carai.app.core.widget

/**
 * 一个桌面小组件要显示的内容。文字都已经按当前语言拼好，原生只管画，不做任何判断和计算。
 * 没登录、没绑车时只有 [hint]，其余为空。
 */
data class HomeWidgetContent(
    val title: String = "",
    /** 最大的那行字，如续航 "486" */
    val value: String = "",
    val unit: String = "",
    /** 进度条 0–100，-1 = 不显示 */
    val progress: Int = -1,
    /** 进度条旁边的字，如 "72%" */
    val progressText: String = "",
    val status: String = "",
    val footer: String = "",
    /** 没有数据时居中显示的一句话 */
    val hint: String = "",
    /** 点击打开的链接（carai://） */
    val link: String = "",
)

/**
 * SPI：原生 KRWidgetModule。把内容存到小组件读得到的地方并立即刷新；用户没添加小组件时也要存，添加后马上有内容。
 * 小组件不一定能运行共享层（iOS、鸿蒙是另一个进程），所以只能由 App 写、它来读。
 */
interface HomeWidgetService {
    fun update(id: String, content: HomeWidgetContent)
}

/** 单测 / 预览 */
class FakeHomeWidgetService : HomeWidgetService {
    val updates = mutableListOf<HomeWidgetContent>()
    override fun update(id: String, content: HomeWidgetContent) { updates += content }
}
