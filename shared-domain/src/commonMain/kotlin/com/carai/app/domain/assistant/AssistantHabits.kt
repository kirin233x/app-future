package com.carai.app.domain.assistant

import com.carai.app.core.storage.AccountStores

/**
 * 这个账号最近用过哪些功能，决定助手开场给哪些快捷按钮。
 * 只存功能名，不存用户说的话；只在本机，不上传。只留最近 [MAX] 次，不再用的会自己退出去。
 */
class AssistantHabits(private val accounts: AccountStores) {
    fun record(function: String) = accounts.current.putString(KEY, (listOf(function) + recent()).take(MAX).joinToString(SEPARATOR))

    /** 用过 [MIN_TIMES] 次以上的，常用的在前；次数相同时最近用的在前 */
    fun frequent(): List<String> =
        recent().groupingBy { it }.eachCount().filterValues { it >= MIN_TIMES }.entries.sortedByDescending { it.value }.map { it.key }

    private fun recent() = accounts.current.getString(KEY).orEmpty().split(SEPARATOR).filter { it.isNotEmpty() }

    private companion object {
        const val KEY = "assistant.habits"
        const val MAX = 50
        const val MIN_TIMES = 3
        const val SEPARATOR = ","
    }
}
