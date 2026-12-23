package com.carai.app.core.net.socket

import com.carai.app.core.lifecycle.AppLifecycle
import com.carai.app.core.log.Logger
import com.carai.app.core.net.Backoff
import com.carai.app.core.net.NetworkMonitor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

enum class SocketState {
    /** 不需要连接：未登录、在后台、没网 */
    IDLE,
    CONNECTING,
    CONNECTED,
    /** 断开了，等待重连 */
    WAITING,
    /** 服务端拒绝（登录失效等），等会话变化后再连 */
    REJECTED,
}

/**
 * @param heartbeatMs 这么久没收到任何消息就发一次 [ping]；手机网络的空闲连接几分钟就会被运营商断开，且双方都不知道
 * @param pongTimeoutMs 发出 [ping] 后这么久仍没有任何消息，判定连接已死
 * @param backgroundGraceMs 进后台多久后断开；切出去看一眼就回来不必重连
 * @param rejectCodes 收到这些关闭码后不再自动重连
 */
data class SocketConfig(
    val ping: String = """{"type":"ping"}""",
    val heartbeatMs: Long = 30_000,
    val pongTimeoutMs: Long = 10_000,
    val connectTimeoutMs: Long = 15_000,
    val backgroundGraceMs: Long = 30_000,
    val retryBaseMs: Long = 1_000,
    val retryMaxMs: Long = 60_000,
    val rejectCodes: Set<Int> = setOf(4001),
)

/**
 * 自己维持的长连接：车况实时推送、客服消息、控车结果。断线退避重连，进后台、断网、退出登录时断开，条件恢复后自动连上。
 *
 * 只保证「连着的时候能收到」：断开期间的消息不会补发，[state] 回到 CONNECTED 时业务要主动拉一次最新数据。
 * 关键结果不要只依赖它，控车结果仍以轮询 / 推送兜底。
 *
 * @param session 用谁的身份连接（用户 id）；null = 不连。变化时断开旧连接重新连
 * @param request 每次连接前调用，取最新的地址与令牌；返回 null 表示现在连不了，稍后重试
 */
class SocketClient(
    private val engine: SocketEngine,
    private val session: Flow<String?>,
    private val lifecycle: AppLifecycle,
    private val network: NetworkMonitor,
    private val config: SocketConfig = SocketConfig(),
    private val request: suspend () -> SocketRequest?,
) {
    private val log = Logger("Socket")
    private var connection: SocketConnection? = null

    private val _state = MutableStateFlow(SocketState.IDLE)
    val state: StateFlow<SocketState> = _state.asStateFlow()

    // 收不过来时丢最旧的：车况类消息只有最新的有意义
    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 128, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    /** 没连上时返回 false，不会排队 */
    fun send(text: String): Boolean {
        if (_state.value != SocketState.CONNECTED) return false
        connection?.send(text) ?: return false
        return true
    }

    /** 进程级调用一次，[scope] 用 AppRuntime.scope（不随页面取消）；取消返回的 Job 即断开 */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun start(scope: CoroutineScope): Job = scope.launch {
        val active = lifecycle.foreground.transformLatest { fg ->
            if (!fg) delay(config.backgroundGraceMs)
            emit(fg)
        }
        combine(session, active, network.online) { s, a, n -> s.takeIf { a && n } }
            .distinctUntilChanged()
            .collectLatest { s -> if (s == null) _state.value = SocketState.IDLE else keepConnected() }
    }

    private suspend fun keepConnected() {
        var attempt = 0
        while (true) {
            val end = connectOnce()
            if (end.rejected) {
                _state.value = SocketState.REJECTED
                log.w("rejected: ${end.reason}")
                awaitCancellation()
            }
            // 连上就断（服务端异常）不能清零，否则会不停地连；真正收到过消息才算恢复正常
            attempt = if (end.healthy) 0 else attempt
            _state.value = SocketState.WAITING
            val wait = Backoff.delayMs(attempt++, config.retryBaseMs, config.retryMaxMs)
            log.i("disconnected (${end.reason}), retry in ${wait}ms")
            delay(wait)
        }
    }

    private class End(val reason: String, val healthy: Boolean = false, val rejected: Boolean = false)

    private suspend fun connectOnce(): End {
        _state.value = SocketState.CONNECTING
        val req = request() ?: return End("no request")
        val events = Channel<SocketEvent>(Channel.UNLIMITED)
        var healthy = false
        val conn = engine.open(req) { events.trySend(it) }
        try {
            when (val first = withTimeoutOrNull(config.connectTimeoutMs) { events.receive() }) {
                null -> return End("connect timeout")
                is SocketEvent.Closed -> return End("closed ${first.code}", rejected = first.code in config.rejectCodes)
                is SocketEvent.Failed -> return End(first.message)
                is SocketEvent.Text, SocketEvent.Open -> Unit
            }
            connection = conn
            _state.value = SocketState.CONNECTED
            while (true) {
                var e = withTimeoutOrNull(config.heartbeatMs) { events.receive() }
                if (e == null) {
                    conn.send(config.ping)
                    e = withTimeoutOrNull(config.pongTimeoutMs) { events.receive() } ?: return End("heartbeat timeout", healthy)
                }
                when (e) {
                    is SocketEvent.Text -> { healthy = true; _messages.tryEmit(e.text) }
                    is SocketEvent.Closed -> return End("closed ${e.code} ${e.reason}", healthy, e.code in config.rejectCodes)
                    is SocketEvent.Failed -> return End(e.message, healthy)
                    SocketEvent.Open -> Unit
                }
            }
        } finally {
            connection = null
            conn.close()
        }
    }
}
