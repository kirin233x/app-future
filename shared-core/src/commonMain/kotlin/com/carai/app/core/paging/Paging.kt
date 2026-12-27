package com.carai.app.core.paging

import com.carai.app.core.result.AppError
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.map
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** 一页数据。[nextKey] 为 null 表示没有更多 */
data class Page<T>(val items: List<T>, val nextKey: String?)

/**
 * 分页数据源：[key] 为 null 表示第一页。游标分页直接返回后端的 cursor；页码分页用 [byPageNumber]。
 */
fun interface PageSource<T> {
    suspend fun load(key: String?, pageSize: Int): AppResult<Page<T>>

    companion object {
        /** 页码分页（从 [firstPage] 开始）：返回条数少于 pageSize 视为最后一页 */
        fun <T> byPageNumber(firstPage: Int = 1, load: suspend (page: Int, pageSize: Int) -> AppResult<List<T>>): PageSource<T> =
            PageSource { key, size ->
                val page = key?.toIntOrNull() ?: firstPage
                load(page, size).map { list -> Page(list, if (list.size < size) null else (page + 1).toString()) }
            }
    }
}

/** 加载更多的状态 */
enum class AppendStatus { IDLE, LOADING, ERROR, END }

/**
 * 列表状态（不可变，UI 直接 collectAsState）。
 * - 首次加载：[refreshing] = true 且 [items] 为空 → 显示整页 loading
 * - 首次失败：[refreshError] != null 且 [items] 为空 → 显示错误页 + 重试
 * - 空列表：[isEmpty]
 */
data class PagingState<T>(
    val items: List<T> = emptyList(),
    val refreshing: Boolean = false,
    val refreshError: AppError? = null,
    val append: AppendStatus = AppendStatus.IDLE,
    val appendError: AppError? = null,
    /** 至少成功加载过一次 */
    val loaded: Boolean = false,
) {
    val isEmpty: Boolean get() = loaded && items.isEmpty() && !refreshing
    val isInitialLoading: Boolean get() = refreshing && items.isEmpty()
    val isInitialError: Boolean get() = refreshError != null && items.isEmpty() && !refreshing
    val endReached: Boolean get() = append == AppendStatus.END
}

/**
 * 分页状态机：下拉刷新、加载更多、失败重试、去重、本地修改（点赞后更新某一项）。
 *
 * ```
 * val paginator = Paginator(scope, keyOf = { it.id }) { key, size -> repo.posts(key, size) }
 * val state by paginator.state.collectAsState()
 * LaunchedEffect(Unit) { paginator.refresh() }
 * ```
 * - 并发保护：刷新会作废进行中的加载更多（旧结果直接丢弃）；加载中重复调用 [loadMore] 忽略。
 * - [scope] 用页面的 `rememberCoroutineScope()`（Kuikly 线程），页面销毁自动取消。
 */
class Paginator<T>(
    private val scope: CoroutineScope,
    val pageSize: Int = 20,
    private val keyOf: ((T) -> Any)? = null,
    private val source: PageSource<T>,
) {
    private val _state = MutableStateFlow(PagingState<T>())
    val state: StateFlow<PagingState<T>> = _state.asStateFlow()

    /** 界面上看到了哪一项。同一份数据换一种排版显示（单列换双列）时，新的列表从这里接着看；由列表组件读写 */
    var anchor: ListAnchor? = null

    private var nextKey: String? = null
    private var generation = 0
    private var job: Job? = null

    /** 重新加载第一页（下拉刷新 / 首次进入 / 筛选条件变化）。保留旧数据直到新数据返回 */
    fun refresh() {
        job?.cancel()
        val gen = ++generation
        _state.update { it.copy(refreshing = true, refreshError = null, appendError = null, append = AppendStatus.IDLE) }
        job = scope.launch {
            val result = source.load(null, pageSize)
            if (gen != generation) return@launch
            when (result) {
                is AppResult.Success -> {
                    nextKey = result.value.nextKey
                    _state.value = PagingState(
                        items = dedupe(emptyList(), result.value.items),
                        append = if (nextKey == null) AppendStatus.END else AppendStatus.IDLE,
                        loaded = true,
                    )
                }
                is AppResult.Failure -> _state.update { it.copy(refreshing = false, refreshError = result.error) }
            }
        }
    }

    /** 加载下一页（列表滑到底部时调用）。刷新中、加载中、已到底、上次失败（需 [retry]）时忽略 */
    fun loadMore() {
        val s = _state.value
        if (!s.loaded || s.refreshing || s.append != AppendStatus.IDLE) return
        launchAppend()
    }

    /** 重试：首屏失败重新刷新，加载更多失败重新加载下一页 */
    fun retry() {
        val s = _state.value
        when {
            !s.loaded || s.isInitialError -> refresh()
            s.append == AppendStatus.ERROR -> launchAppend()
        }
    }

    /** 本地修改列表（点赞、删除、插入新发布的帖子），不触发网络 */
    fun update(transform: (List<T>) -> List<T>) {
        _state.update { it.copy(items = transform(it.items)) }
    }

    /** 替换满足条件的项 */
    fun updateItem(predicate: (T) -> Boolean, transform: (T) -> T) = update { list -> list.map { if (predicate(it)) transform(it) else it } }

    private fun launchAppend() {
        val gen = generation
        val key = nextKey ?: run { _state.update { it.copy(append = AppendStatus.END) }; return }
        _state.update { it.copy(append = AppendStatus.LOADING, appendError = null) }
        job = scope.launch {
            val result = source.load(key, pageSize)
            if (gen != generation) return@launch
            when (result) {
                is AppResult.Success -> {
                    nextKey = result.value.nextKey
                    _state.update {
                        it.copy(
                            items = dedupe(it.items, result.value.items),
                            append = if (nextKey == null) AppendStatus.END else AppendStatus.IDLE,
                        )
                    }
                }
                is AppResult.Failure -> _state.update { it.copy(append = AppendStatus.ERROR, appendError = result.error) }
            }
        }
    }

    private fun dedupe(old: List<T>, new: List<T>): List<T> {
        val k = keyOf ?: return old + new
        val seen = old.mapTo(HashSet()) { k(it) }
        return old + new.filter { seen.add(k(it)) }
    }
}
