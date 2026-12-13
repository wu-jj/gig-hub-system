package com.scxd.gig.app.ui.statistics

import androidx.lifecycle.ViewModel
import com.scxd.gig.app.core.network.ApiException
import com.scxd.gig.app.data.model.StatisticsFilters
import com.scxd.gig.app.data.model.StatisticsSummary
import com.scxd.gig.app.data.repository.StatisticsRepository
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import java.time.LocalDate
import java.time.ZoneId

/** 同条件翻页，下钻人员可叠加归属人约束。返回摘要时恢复原筛选。 */
internal data class StatisticsRequest(
    val filters: StatisticsFilters = StatisticsFilters(LocalDate.now(ZoneId.of("Asia/Hong_Kong")).toString()),
    val metric: String? = null,
    val person: Long? = null,
    val page: Int = 1,
    val type: String = "DEBUG"
) {
    val applied: StatisticsFilters get() = person?.let { filters.copy(assignee = it.toString()) } ?: filters

    fun summary() = StatisticsRequest(filters, type = type)

    /** 周期和日期跨业务线保留，机台、人员、状态等附加条件只用于当前业务线。 */
    fun switchTo(next: String) = StatisticsRequest(StatisticsFilters(filters.date, filters.period), type = next)
}

internal fun StatisticsFilters.validationError(): String? = when {
    runCatching { LocalDate.parse(date) }.isFailure -> "请选择有效日期"
    assignee.isNotBlank() && (assignee.trim().toLongOrNull() ?: 0) <= 0 -> "人员编号须为正整数"
    lineId.isNotBlank() && (lineId.trim().toLongOrNull() ?: 0) <= 0 -> "产线编号须为正整数"
    else -> null
}

/** 结果随查询条件一起更新，防止翻页或权限变化后旧工单暂时显示在新标题下。 */
internal data class StatisticsState(
    val request: StatisticsRequest = StatisticsRequest(),
    val result: StatisticsSummary? = null,
    val error: String? = null,
    val loading: Boolean = true,
    val refreshing: Boolean = false
) {
    /** 同一查询刷新时保留当前列表。更换指标或翻页清空工单，更换范围或业务线连摘要一起清空。 */
    fun startQuery(next: StatisticsRequest): StatisticsState {
        val keepPage = next == request && result != null
        val retained = when {
            keepPage -> result
            request.type == next.type && request.applied == next.applied -> result?.copy(orders = emptyList(), hasMore = false)
            else -> null
        }
        return StatisticsState(next, retained, refreshing = keepPage)
    }
}

internal class StatisticsViewModel(
    private val repository: StatisticsRepository,
    type: String
) : ViewModel() {
    private val mutable = MutableStateFlow(StatisticsState(StatisticsRequest(type = type)))
    val state = mutable.asStateFlow()
    private val generation = MutableStateFlow(0L)

    fun query(request: StatisticsRequest = state.value.request) {
        mutable.value = state.value.startQuery(request)
        generation.value++
    }

    /** 返回统计页时重新查询当前状态。取消中的网络响应不得覆盖已切换的筛选。 */
    suspend fun observe() {
        try {
            generation.collectLatest { current ->
                val request = state.value.request
                val result = repository.query(request.type, request.applied, request.metric, request.page)
                currentCoroutineContext().ensureActive()
                if (current != generation.value) return@collectLatest
                val error = result.exceptionOrNull()?.let {
                    if (it is ApiException && !it.isNetwork) it.message else "统计查询失败，请检查网络后重试"
                }
                mutable.value = StatisticsState(request, result.getOrNull(), error, loading = false)
            }
        } finally {
            mutable.value = StatisticsState(state.value.request)
        }
    }
}
