package com.carai.app.domain.api.mock

import com.carai.app.core.i18n.AppLanguage
import com.carai.app.core.i18n.AppLocale

/** 模拟服务端按 Accept-Language 返回的内容。只给 mock 用：App 自己的文案一律 `i18n("id")` */
internal fun mockText(zh: String, en: String): String = if (AppLocale.current == AppLanguage.ZH_HANS) zh else en
