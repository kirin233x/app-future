package com.carai.app.core.i18n

import kotlin.reflect.KProperty

/**
 * 一条文案，包含全部语言。用 [text] 创建，集中写在各模块的 `XxxTexts.kt`，页面只引用名字：
 * ```
 * internal object OrderTexts {
 *     val myOrders by text(zh = "我的订单", en = "My orders")
 *     fun total(n: Int) = text(zh = "共 $n 件", en = plural(n, "1 item", "$n items")).value
 * }
 *
 * AppTopBar(OrderTexts.myOrders, topInset)
 * ```
 * 每次读取都按当前语言取值，切换语言后页面立即更新。
 *
 * 加一种语言（以日语为例）：[AppLanguage] 加 `JA` → 这里和 [text] 加参数 `ja: String? = null` →
 * [value] 加一行 `AppLanguage.JA -> ja ?: en`。之后逐条补 `ja = "..."`，没补的显示英文。
 */
class LocalText internal constructor(val zh: String, val en: String) {
    val value: String
        get() = when (AppLocale.current) {
            AppLanguage.ZH_HANS -> zh
            AppLanguage.EN -> en
        }

    operator fun getValue(thisRef: Any?, property: KProperty<*>): String = value
}

fun text(zh: String, en: String) = LocalText(zh, en)
