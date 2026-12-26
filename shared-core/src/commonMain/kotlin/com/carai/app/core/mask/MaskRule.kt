package com.carai.app.core.mask

/** 一种脱敏方式：原值 → 可以打印的值 */
fun interface MaskRule {
    fun mask(value: String): String

    companion object {
        /** 完全不显示：密码、令牌、密钥 */
        val HIDE = MaskRule { "***" }
        val PHONE = MaskRule(Masker::phone)
        val EMAIL = MaskRule(Masker::email)
        val NAME = MaskRule(Masker::name)
        val ADDRESS = MaskRule { Masker.address(it) }
        val VIN = MaskRule(Masker::vin)
        val PLATE = MaskRule(Masker::plate)

        /** 经纬度只留 1 位小数（约 10 公里），能看出城市、看不出住址 */
        val COORDINATE = MaskRule { v -> v.indexOf('.').let { if (it < 0) v else v.take(it + 2) + "***" } }

        /** 保留首尾若干位 */
        fun keep(start: Int, end: Int) = MaskRule { Masker.mask(it, start, end) }
    }
}

/**
 * 哪些字段、用什么规则。
 * @param names 字段名；比较时忽略大小写、下划线和短横线（id_card = idCard = Id-Card）
 * @param contains true：字段名包含就算（token 命中 accessToken）；false：必须相同（短名字用这个，避免误伤）
 */
class MaskField(names: Collection<String>, val rule: MaskRule, val contains: Boolean = false) {
    constructor(vararg names: String, rule: MaskRule, contains: Boolean = false) : this(names.toList(), rule, contains)

    private val names: Set<String> = names.map(::normalize).toSet()

    internal fun matches(normalizedKey: String): Boolean = if (contains) names.any { it in normalizedKey } else normalizedKey in names

    companion object {
        internal fun normalize(key: String): String = key.lowercase().filter { it != '_' && it != '-' }

        /** 默认规则表。要脱敏的字段在这里加一行；同一个字段命中多条时用前面的 */
        val DEFAULTS: List<MaskField> = listOf(
            // 凭证
            MaskField(
                "password", "passwd", "pwd", "token", "secret", "authorization", "cookie", "apikey", "accesskey", "signature", "credential",
                rule = MaskRule.HIDE, contains = true,
            ),
            MaskField("ak", "sk", "sign", "smscode", "verifycode", "captcha", rule = MaskRule.HIDE),
            // 证件与支付
            MaskField("idcard", "idnumber", "bankcard", "cvv", rule = MaskRule.HIDE, contains = true),
            // 个人信息
            MaskField("phone", "mobile", "phonenumber", "tel", "contactphone", rule = MaskRule.PHONE),
            MaskField("email", rule = MaskRule.EMAIL),
            MaskField("realname", "contactname", "receivername", "ownername", rule = MaskRule.NAME),
            MaskField("address", "addressdetail", "detailaddress", rule = MaskRule.ADDRESS),
            // 车辆与位置
            MaskField("vin", "framenumber", rule = MaskRule.VIN),
            MaskField("plate", "plateno", "platenumber", "licenseplate", rule = MaskRule.PLATE),
            MaskField("lat", "lng", "lon", "latitude", "longitude", rule = MaskRule.COORDINATE),
        )
    }
}
