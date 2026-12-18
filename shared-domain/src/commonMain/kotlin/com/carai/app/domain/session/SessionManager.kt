package com.carai.app.domain.session

import com.carai.app.core.storage.KeyValueStore
import com.carai.app.core.storage.getObject
import com.carai.app.core.storage.putObject
import com.carai.app.core.log.Logger
import com.carai.app.core.time.AppClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 登录态的持久化 */
class SessionStore(private val kv: KeyValueStore) {
    fun load(): Session? = kv.getObject<Session>(KEY)
    fun save(session: Session) = kv.putObject(KEY, session)
    fun clear() = kv.remove(KEY)

    private companion object {
        const val KEY = "session"
    }
}

/** 登出原因，UI 可据此决定是否弹 "登录已过期" */
enum class LogoutReason { USER, EXPIRED, UNAUTHORIZED, ENV_CHANGED }

/**
 * 全局登录态（单一数据源）。
 * - UI 用 `state` 观察：Compose 里 `sessionManager.state.collectAsState()`
 * - 网络层的 AuthInterceptor 读取 [token] 注入 Header，收到 401 时调用 [logout]
 */
class SessionManager(
    private val store: SessionStore,
    private val clock: AppClock,
) {
    private val log = Logger("Session")
    private val _state = MutableStateFlow(restore())
    val state: StateFlow<Session?> = _state.asStateFlow()

    private val _lastLogoutReason = MutableStateFlow<LogoutReason?>(null)
    val lastLogoutReason: StateFlow<LogoutReason?> = _lastLogoutReason.asStateFlow()

    val current: Session? get() = _state.value?.takeUnless { it.isExpired(clock.nowMillis()) }
    val isLoggedIn: Boolean get() = current != null
    val token: String? get() = current?.token

    private val listeners = mutableListOf<(Session?) -> Unit>()

    /** 登录 / 登出回调（埋点 userId 同步等非 UI 场景；UI 请用 [state]） */
    fun addListener(listener: (Session?) -> Unit) { listeners += listener }

    fun login(session: Session) {
        store.save(session)
        _state.value = session
        _lastLogoutReason.value = null
        log.i("login: uid=${session.user.id}")
        listeners.toList().forEach { it(session) }
    }

    fun updateUser(user: User) {
        val s = _state.value ?: return
        login(s.copy(user = user))
    }

    fun logout(reason: LogoutReason = LogoutReason.USER) {
        if (_state.value == null) return
        store.clear()
        _state.value = null
        _lastLogoutReason.value = reason
        log.i("logout: $reason")
        listeners.toList().forEach { it(null) }
    }

    private fun restore(): Session? {
        val s = store.load() ?: return null
        if (s.isExpired(clock.nowMillis())) {
            store.clear()
            return null
        }
        return s
    }
}
