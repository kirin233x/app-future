package com.carai.app.domain.session

import com.carai.app.core.json.AppJson
import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.secure.SecureStore
import com.carai.app.core.storage.KeyValueStore
import com.carai.app.core.storage.getObject
import com.carai.app.core.log.Logger
import com.carai.app.core.time.AppClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.withContext
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

/**
 * 登录态的持久化，只放系统安全存储。写不进去时不存，本次运行照常使用，下次启动要重新登录：令牌不能以明文落盘。
 *
 * [kv] 里只有两样东西：旧版本留下的明文登录态（读到就搬走并删除）；[STALE] 标记，表示安全存储里的那份已经作废。
 * 有标记是因为密钥库出问题时连删除都可能失败，不标记的话重启后会恢复已退出或被替换的登录。
 */
class SessionStore(private val secure: SecureStore, private val kv: KeyValueStore) {
    private val log = Logger("SessionStore")

    /** false = 最近一次没存进去，重启后要重新登录 */
    val saved: Boolean get() = !kv.getBoolean(STALE, false)

    fun load(): Session? = (loadSecure() ?: kv.getObject<Session>(KEY)?.also(::save)).also { kv.remove(KEY) }

    private fun loadSecure(): Session? {
        if (!saved) {
            secure.remove(KEY)
            return null
        }
        val raw = secure.get(KEY) ?: return null
        return runCatching { AppJson.decodeFromString(Session.serializer(), raw) }
            // 不带异常信息：里面可能有原文
            .onFailure { log.w("saved session is damaged, login again") }.getOrNull()
    }

    /** 返回是否真正存下来了 */
    fun save(session: Session): Boolean {
        val saved = secure.put(KEY, AppJson.encodeToString(Session.serializer(), session))
        kv.putBoolean(STALE, !saved)
        if (!saved) {
            log.w("secure store unavailable, keep the session in memory only")
            secure.remove(KEY)
        }
        return saved
    }

    fun clear() {
        kv.putBoolean(STALE, true)
        secure.remove(KEY)
    }

    private companion object {
        const val KEY = "session"
        const val STALE = "session_stale"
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
 * - 网络层的 AuthInterceptor 读取 [current] 注入 Header，令牌失效时调用 [logout]
 * - 异步操作要写回账号数据时，用 [Session.loginId] 核对还是不是发起时的那次登录；请求成功后要通知别处、或接着发下一个请求的，放进 [sameLogin]
 *
 * 页面和原生页面在两条线程上使用它，所以状态都用原子更新，见 [persist]。
 */
class SessionManager(
    private val store: SessionStore,
    private val clock: AppClock,
) {
    private val log = Logger("Session")
    private val nextLoginId = MutableStateFlow(0L)
    private val _state = MutableStateFlow(restore())
    val state: StateFlow<Session?> = _state.asStateFlow()

    private val _savedOnDevice = MutableStateFlow(_state.value == null || store.saved)
    /** false = 系统安全存储不可用，登录只在本次运行有效，界面要告诉用户 */
    val savedOnDevice: StateFlow<Boolean> = _savedOnDevice.asStateFlow()

    private val _lastLogoutReason = MutableStateFlow<LogoutReason?>(null)
    val lastLogoutReason: StateFlow<LogoutReason?> = _lastLogoutReason.asStateFlow()

    val current: Session? get() = _state.value?.takeUnless { it.isExpired(clock.nowMillis()) }
    val isLoggedIn: Boolean get() = current != null
    val token: String? get() = current?.token

    /** 现在是第几次登录，没登录为 null。含义见 [Session.loginId] */
    val loginId: Long? get() = _state.value?.loginId

    /**
     * 一件事从头到尾只用 [loginId] 这一次登录，默认是现在这次（没登录也算一种）。
     * 期间退出、换了账号或重新登录：没发的请求不再发，发出去的结果作废，都返回 [AppError.Unauthorized]。
     * ```
     * session.sameLogin { repo.cancel(id) }.onSuccess { events.post(OrderChanged(it)) }
     * ```
     */
    suspend fun <T> sameLogin(loginId: Long? = this.loginId, block: suspend () -> AppResult<T>): AppResult<T> {
        if (this.loginId != loginId) return AppResult.Failure(AppError.Unauthorized())
        val result = withContext(LoginBinding(loginId)) { block() }
        return if (this.loginId == loginId) result else AppResult.Failure(AppError.Unauthorized())
    }

    private var listeners: List<(Session?) -> Unit> = emptyList()

    /** 登录 / 登出回调（埋点 userId 同步等非 UI 场景；UI 请用 [state]） */
    fun addListener(listener: (Session?) -> Unit) { listeners = listeners + listener }

    fun login(session: Session) {
        val next = session.copy(loginId = newLoginId())
        _state.value = next
        persist()
        _lastLogoutReason.value = null
        log.i("login: uid=${next.user.id}")
        notifyListeners()
    }

    /** 换新令牌。[from] 是换之前的会话；期间已登出或重新登录过就丢弃结果，返回 null */
    fun renew(from: Session, tokens: SessionTokens): Session? {
        val next = change(from.loginId) { s ->
            if (s.refreshToken != from.refreshToken) null
            else s.copy(
                token = tokens.token,
                // 服务端不轮换时沿用旧的
                refreshToken = tokens.refreshToken.ifBlank { s.refreshToken },
                expiresAtMillis = tokens.expiresAtMillis,
                refreshExpiresAtMillis = if (tokens.refreshExpiresAtMillis > 0) tokens.refreshExpiresAtMillis else s.refreshExpiresAtMillis,
            )
        } ?: return null
        log.i("token renewed")
        return next
    }

    /** 改用户资料，登录不变。[loginId] 是发起修改时的登录，已经不是它就不改，返回 null */
    fun updateUser(loginId: Long, transform: (User) -> User): User? {
        val next = change(loginId) { it.copy(user = transform(it.user)) } ?: return null
        notifyListeners()
        return next.user
    }

    fun logout(reason: LogoutReason = LogoutReason.USER) { logoutWhen(reason) { true } }

    /**
     * 只退出 [userId] 这个账号。返回 false 表示现在登录的是别的账号，没有动它；
     * true 表示这台手机上没有别人在用：刚退出，或本来就没登录
     */
    internal fun logoutAccount(userId: String): Boolean = logoutWhen(LogoutReason.USER) { it.user.id == userId }.let { it == null || it.user.id == userId }

    /** 令牌失效时登出。[expired] 之后又登录过、或令牌已经换新的，不受影响 */
    internal fun logoutIfStill(expired: Session, reason: LogoutReason) { logoutWhen(reason) { it.loginId == expired.loginId && it.token == expired.token } }

    /** 判断和退出是一步，中间不会插进别的登录。返回判断时的登录态 */
    private fun logoutWhen(reason: LogoutReason, match: (Session) -> Boolean): Session? {
        val before = _state.getAndUpdate { it?.takeUnless(match) }
        if (before == null || !match(before)) return before
        persist()
        if (_state.value == null) _lastLogoutReason.value = reason
        log.i("logout: $reason")
        notifyListeners()
        return before
    }

    /** 给的是现在的登录态：另一条线程可能刚退出又登录了，不能让监听者停在旧的上面 */
    private fun notifyListeners() = listeners.forEach { it(_state.value) }

    /** 只改 [loginId] 这次登录的会话；[transform] 返回 null 表示不改 */
    private fun change(loginId: Long, transform: (Session) -> Session?): Session? {
        while (true) {
            val now = _state.value?.takeIf { it.loginId == loginId } ?: return null
            val next = transform(now) ?: return null
            if (_state.compareAndSet(now, next)) {
                persist()
                return next
            }
        }
    }

    /** 两条线程同时改时，保证最后存下来的是最新值 */
    private fun persist() {
        do {
            val snapshot = _state.value
            if (snapshot == null) store.clear()
            _savedOnDevice.value = snapshot == null || store.save(snapshot)
        } while (_state.value !== snapshot)
    }

    private fun newLoginId(): Long = nextLoginId.updateAndGet { it + 1 }

    private fun restore(): Session? {
        val s = store.load() ?: return null
        if (s.isExpired(clock.nowMillis())) {
            store.clear()
            return null
        }
        return s.copy(loginId = newLoginId())
    }
}

/** 这个协程里的请求只能用 [loginId] 这次登录的身份，由 AuthInterceptor 在取令牌的那一刻核对，见 [SessionManager.sameLogin] */
internal class LoginBinding(val loginId: Long?) : AbstractCoroutineContextElement(LoginBinding) {
    companion object : CoroutineContext.Key<LoginBinding>
}
