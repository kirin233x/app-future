package com.carai.app.core.recent

import com.carai.app.core.storage.AccountStores
import com.carai.app.core.storage.getObject
import com.carai.app.core.storage.putObject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * 用户看过哪些新功能、引导（`core.seen`），按账号分开记。内容改了想让大家再看一次，就把 version 加一。
 * ```
 * if (core.seen.isNew("guide.car", version = 2)) { …; core.seen.mark("guide.car", 2) }
 * ```
 */
class SeenRecords(private val accounts: AccountStores) {
    private val _changes = MutableStateFlow(0)
    /** 记录变了、换了账号，用来刷新红点 */
    val changes: StateFlow<Int> = _changes.asStateFlow()

    private var guided = false

    private fun all(): Map<String, Int> = accounts.current.getObject<Map<String, Int>>(KEY).orEmpty()

    fun isNew(id: String, version: Int = 1): Boolean = (all()[id] ?: 0) < version

    fun mark(id: String, version: Int = 1) {
        if (!isNew(id, version)) return
        accounts.current.putObject(KEY, all() + (id to version))
        _changes.update { it + 1 }
    }

    /** 引导能不能出现：没看过，而且这次启动还没出现过别的引导 */
    fun canGuide(id: String, version: Int = 1): Boolean = !guided && isNew(id, version)

    /** 引导一出现就算看过：中途杀掉 App 的用户不会每次都被拦一遍 */
    fun guideShown(id: String, version: Int = 1) {
        guided = true
        mark(id, version)
    }

    fun onUserChanged() = _changes.update { it + 1 }

    private companion object {
        const val KEY = "seen"
    }
}
