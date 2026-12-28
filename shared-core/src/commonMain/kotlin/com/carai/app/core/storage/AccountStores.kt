package com.carai.app.core.storage

/**
 * 属于账号的数据存在哪里（`core.accounts`）：每个账号一个单独的 KV 实例，没登录时是访客的那一个。
 * ```
 * core.accounts.current.putObject("draft.post", draft)
 * ```
 * 键里不用写用户 id。注销账号时整个实例清空，所以新增的数据放进来就会一起删掉，不用另外登记；
 * 换一个账号还应该在的（主题、语言、搜索历史）才放 [KvIds] 里按设备存。
 */
class AccountStores(private val open: (id: String) -> KeyValueStore, private val currentUserId: () -> String?) {
    /** 当前登录的用户，没登录为 null */
    val userId: String? get() = currentUserId()

    /** 当前账号的。账号随时会换，每次读写时再取，不要存成变量 */
    val current: KeyValueStore get() = of(userId)

    fun of(userId: String?): KeyValueStore = open(if (userId == null) GUEST else ACCOUNT + userId)

    /** 注销账号后清空 */
    fun clear(userId: String) = of(userId).clear()

    private companion object {
        const val GUEST = "app_guest"
        const val ACCOUNT = "account_"
    }
}
