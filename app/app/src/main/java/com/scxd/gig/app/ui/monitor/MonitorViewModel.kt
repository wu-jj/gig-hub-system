package com.scxd.gig.app.ui.monitor

import androidx.lifecycle.ViewModel
import com.scxd.gig.app.core.network.ApiException
import com.scxd.gig.app.data.model.WorkflowMonitor
import com.scxd.gig.app.data.model.WorkflowRules
import com.scxd.gig.app.data.model.WorkflowWorkshop
import com.scxd.gig.app.data.repository.WorkflowRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlin.time.TimeSource

/** 快照和规则可以独立加载失败。失去访问权时，两者和已选车间必须同时清空。 */
internal data class MonitorState(
    val workshops: List<WorkflowWorkshop> = emptyList(),
    val selected: WorkflowWorkshop? = null,
    val snapshot: WorkflowMonitor? = null,
    val rules: WorkflowRules? = null,
    val loading: Boolean = true,
    val error: String? = null,
    val rulesError: String? = null,
    val accessDenied: Boolean = false
) {
    /** 授权车间变更时只保留仍可见的选择，其他车间的快照、规则及错误不得沿用。 */
    fun withWorkshops(options: List<WorkflowWorkshop>, preferredId: Long?): MonitorState {
        val workshop = options.find { it.id == preferredId } ?: options.firstOrNull()
            ?: return MonitorState(loading = false)
        return if (selected == workshop) copy(workshops = options, loading = true)
        else MonitorState(options, workshop)
    }
}

/** 车间选择只在当前页面内记忆。手动刷新、切换车间均取消上一轮未完成的请求。 */
internal class MonitorViewModel(
    private val repository: WorkflowRepository,
    defaultWorkshop: Long?
) : ViewModel() {
    private val mutable = MutableStateFlow(MonitorState())
    val state = mutable.asStateFlow()
    private val requests = MutableStateFlow(0L)
    private var preferredId = defaultWorkshop

    fun select(workshop: WorkflowWorkshop) {
        if (workshop !in state.value.workshops || workshop == state.value.selected) return
        preferredId = workshop.id
        mutable.value = state.value.withWorkshops(state.value.workshops, workshop.id)
        refresh()
    }

    fun refresh() {
        requests.value++
    }

    /** 协程由当前页面的 RESUMED 生命周期持有，退到后台或进详情立即取消。 */
    suspend fun observe() {
        try {
            requests.collectLatest { generation ->
                while (currentCoroutineContext().isActive) {
                    mutable.value = state.value.copy(loading = true, error = null)
                    val started = TimeSource.Monotonic.markNow()
                    val next = load(generation)
                    // apiData 会将部分取消异常包装成 Result，提交前仍需核对协程和请求代次。
                    currentCoroutineContext().ensureActive()
                    if (generation != requests.value) return@collectLatest
                    preferredId = next.selected?.id ?: preferredId
                    mutable.value = next
                    // 拒绝访问后暂停轮询，等待用户主动重试或重新进入页面。
                    if (next.accessDenied) return@collectLatest
                    delay((30_000L - started.elapsedNow().inWholeMilliseconds).coerceAtLeast(1_000L))
                }
            }
        } finally {
            mutable.value = MonitorState()
        }
    }

    private suspend fun load(generation: Long): MonitorState {
        val options = repository.workshops().getOrElse { return failure(it) }
        currentCoroutineContext().ensureActive()
        if (generation != requests.value) return state.value
        val scoped = state.value.withWorkshops(options, preferredId)
        mutable.value = scoped
        val workshop = scoped.selected ?: return scoped
        return loadMonitor(options, workshop, repository::monitor, repository::rules)
    }
}

/** 任一请求返回 401/403 即取消另一个请求，避免在慢请求结束前继续展示过期数据。 */
internal suspend fun loadMonitor(
    options: List<WorkflowWorkshop>,
    workshop: WorkflowWorkshop,
    monitor: suspend (Long) -> Result<WorkflowMonitor>,
    rules: suspend (Long) -> Result<WorkflowRules>
): MonitorState = try {
    coroutineScope {
        val pendingRules = async { rules(workshop.id).checkAccess() }
        val snapshot = monitor(workshop.id).checkAccess()
        val config = pendingRules.await()
        val data = snapshot.getOrNull()?.takeIf { it.workshopId == workshop.id }
        val rule = config.getOrNull()?.takeIf { it.workshopId == workshop.id }
        MonitorState(
            options, workshop, data, rule, loading = false,
            error = if (data == null) snapshot.exceptionOrNull()?.displayMessage() ?: "车间数据不一致，请刷新" else null,
            rulesError = if (rule == null) config.exceptionOrNull()?.displayMessage() ?: "车间规则不一致，请刷新" else null
        )
    }
} catch (denied: ApiException) {
    failure(denied)
}

private fun <T> Result<T>.checkAccess(): Result<T> = onFailure {
    if (it is ApiException && (it.isForbidden || it.isUnauthorized)) throw it
}

private fun Throwable.displayMessage() =
    if (this is ApiException && !isNetwork) message else "加载失败，请检查网络或稍后再试"

private fun failure(error: Throwable) = MonitorState(
    loading = false,
    error = error.displayMessage(),
    accessDenied = error is ApiException && (error.isForbidden || error.isUnauthorized)
)
