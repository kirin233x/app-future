package com.carai.app.domain.session

import com.carai.app.core.json.AppJson
import com.carai.app.core.secure.SecureStore
import com.carai.app.core.storage.KeyValueStore
import com.carai.app.core.storage.getObject
import com.carai.app.core.storage.putObject
import com.carai.app.core.log.Logger
import com.carai.app.core.time.AppClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 登录态的持久化：令牌放系统安全存储；旧版本存在 MMKV 里的，第一次读取时搬过来并删掉原文。
 * 个别机型的系统密钥库不可用，写不进去时退回 MMKV：宁可降低保护级别，也不能让用户每次启动都要登录。
 */
class SessionStore(private val secure: SecureStore, private val kv: KeyValueStore) {
    private val log = Logger("SessionStore")

    fun load(): Session? {
        secure.get(KEY)?.let { raw -> runCatching { AppJson.decodeFromString(Session.serializer(), raw) }.getOrNull()?.let { return it } }
        return kv.getObject<Session>(KEY)?.also(::save)
    }

    fun save(session: Session) {
        if (secure.put(KEY, AppJson.encodeToString(Session.serializer(), session))) {
            kv.remove(KEY)
        } else {
            log.w("secure store unavailable, fall back to kv")
            // 安全存储里可能还留着旧的，读取时它优先
            secure.remove(KEY)
            kv.putObject(KEY, session)
        }
    }

    fun clear() {
        secure.remove(KEY)
        kv.remove(KEY)
    }

    private companion object {
        const val KEY = "session"
    }
}

/** 一次换新得到的令牌 */
data class SessionTokens(
    val token: String,
    val refreshToken: String = "",
    val expiresAtMillis: Long = 0,
    val refreshExpiresAtMillis: Long = 0,
)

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

    private var listeners: List<(Session?) -> Unit> = emptyList()

    /** 登录 / 登出回调（埋点 userId 同步等非 UI 场景；UI 请用 [state]） */
    fun addListener(listener: (Session?) -> Unit) { listeners = listeners + listener }

    fun login(session: Session) {
        store.save(session)
        _state.value = session
        _lastLogoutReason.value = null
        log.i("login: uid=${session.user.id}")
        listeners.forEach { it(session) }
    }

    /** 换新令牌。[from] 是换之前的会话：期间已登出或换了账号就丢弃结果，返回 false */
    fun renew(from: Session, tokens: SessionTokens): Boolean {
        val s = _state.value ?: return false
        if (s.refreshToken != from.refreshToken || s.user.id != from.user.id) return false
        val next = s.copy(
            token = tokens.token,
            // 服务端不轮换时沿用旧的
            refreshToken = tokens.refreshToken.ifBlank { s.refreshToken },
            expiresAtMillis = tokens.expiresAtMillis,
            refreshExpiresAtMillis = if (tokens.refreshExpiresAtMillis > 0) tokens.refreshExpiresAtMillis else s.refreshExpiresAtMillis,
        )
        store.save(next)
        _state.value = next
        log.i("token renewed")
        return true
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
        listeners.forEach { it(null) }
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
