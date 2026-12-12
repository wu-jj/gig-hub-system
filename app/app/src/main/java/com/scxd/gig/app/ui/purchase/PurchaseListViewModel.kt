package com.scxd.gig.app.ui.purchase

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.scxd.gig.app.core.constant.Perm
import com.scxd.gig.app.core.util.TimeUtil
import com.scxd.gig.app.data.model.PageResult
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import com.scxd.gig.app.core.session.SessionStore
import com.scxd.gig.app.data.model.PurchaseOrderDto
import com.scxd.gig.app.data.model.PurchaseQueryBody
import com.scxd.gig.app.data.repository.PurchaseRepository
import com.scxd.gig.app.data.repository.RepairRepository
import com.scxd.gig.app.ui.common.PagedState
import com.scxd.gig.app.ui.common.failed
import com.scxd.gig.app.ui.common.loadingMore
import com.scxd.gig.app.ui.common.refreshing
import com.scxd.gig.app.ui.common.withPage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 采购列表。
 *
 * 默认只看各采购组的最新版本：驳回后的旧版本仍在同组里，混在一起看容易把旧版本当成当前进度；
 * 需要核对历史版本时把开关关掉，详情页也会列出同组全部版本。
 */
class PurchaseListViewModel(
    private val repository: PurchaseRepository,
    private val sessionStore: SessionStore,
    initialStatus: String? = null,
    private val repairRepository: RepairRepository,
    private val followOnly: Boolean = false
) : ViewModel() {

    data class UiState(
        val list: PagedState<PurchaseOrderDto> = PagedState(),
        val filters: PurchaseQueryBody = PurchaseQueryBody(),
        val people: Map<Long, String> = emptyMap(),
        val optionsError: String? = null,
        val status: String? = null,
        val keyword: String = "",
        val latestOnly: Boolean = true,
        val mineOnly: Boolean = false
    )

    private val _state = MutableStateFlow(UiState(status = initialStatus))
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var generation = 0
    private var appliedQuery = PurchaseQueryBody()

    fun loadOptions() {
        val user = sessionStore.user ?: return
        viewModelScope.launch {
            val people = if (user.hasPermission(Perm.REPAIR_CANDIDATES)) repairRepository.candidates() else null
            _state.update { current ->
                current.copy(
                    people = people?.getOrNull().orEmpty().mapNotNull { person ->
                        person.id?.let { it to person.displayLabel }
                    }.toMap(),
                    optionsError = (people?.exceptionOrNull())?.let { "候选读取失败：${it.message}" }
                )
            }
        }
    }

    fun applyFilters(filters: PurchaseQueryBody) {
        _state.update { it.copy(filters = filters, mineOnly = it.mineOnly && filters.requesterId == null) }
        load(1)
    }

    fun onStatusChange(status: String?) {
        _state.update { it.copy(status = status) }
        load(1)
    }

    fun onKeywordChange(keyword: String) {
        _state.update { it.copy(keyword = keyword) }
    }

    fun onLatestOnlyChange(latestOnly: Boolean) {
        _state.update { it.copy(latestOnly = latestOnly) }
        load(1)
    }

    fun onMineOnlyChange(mineOnly: Boolean) {
        _state.update { it.copy(mineOnly = mineOnly, filters = it.filters.copy(requesterId = null)) }
        load(1)
    }

    fun refresh() {
        load(1)
    }

    fun loadMore() {
        val list = _state.value.list
        if (!list.hasMore || list.loading || list.loadingMore) return
        load(list.page + 1)
    }

    private fun load(page: Int) {
        val current = _state.value
        if (page > 1 && (current.list.loading || current.list.loadingMore)) return
        val request = ++generation
        val body = if (page == 1) current.query(sessionStore.user?.userId) else appliedQuery
        val changed = body != appliedQuery
        appliedQuery = body
        _state.update {
            val list = if (changed) PagedState<PurchaseOrderDto>() else it.list
            it.copy(list = if (page <= 1) list.refreshing() else list.loadingMore())
        }

        viewModelScope.launch {
            val allFollow = followOnly && body.status == null
            val response = if (allFollow) {
                // 接口只接受一个状态，三组按同一页号并行读取。任一失败则保留原页并整体重试。
                val parts = coroutineScope {
                    FOLLOW_STATUSES.map { status ->
                        async { repository.query(body.copy(status = status, latestOnly = true), page, PAGE_SIZE) }
                    }.awaitAll()
                }
                runCatching { mergeFollowPage(parts.map { it.getOrThrow() }, page, PAGE_SIZE) }
            } else repository.query(body, page, PAGE_SIZE)
            if (request != generation) return@launch
            response
                .onSuccess { result ->
                    _state.update {
                        val merged = it.list.withPage(result, page)
                        it.copy(list = if (allFollow) merged.sortFollowOrders() else merged)
                    }
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(list = it.list.failed(error.message ?: "加载失败", page))
                    }
                }
        }
    }

    private companion object {
        const val PAGE_SIZE = 20
    }
}

/** 采购跟进只包含待登记、在采购和待领用的最新版本。 */
internal val FOLLOW_STATUSES = setOf("APPROVED", "PROCURING", "ARRIVED")

/** 总数累加，页数取最长的一组。短组读完后继续取长组，避免漏掉其余日期。 */
internal fun mergeFollowPage(
    parts: List<PageResult<PurchaseOrderDto>>, page: Int, pageSize: Int
): PageResult<PurchaseOrderDto> {
    val rows = parts.flatMap { it.content }
    val pages = parts.maxOfOrNull { it.totalPages } ?: 0
    return PageResult(
        content = rows, totalElements = parts.sumOf { it.totalElements }, totalPages = pages,
        number = page - 1, size = pageSize * parts.size, first = page == 1,
        last = page >= pages, numberOfElements = rows.size, empty = rows.isEmpty()
    )
}

/** 各状态的日期范围不同，追加后需全量重排。同一采购单跨状态翻页时以较新读取的记录为准。 */
internal fun PagedState<PurchaseOrderDto>.sortFollowOrders(): PagedState<PurchaseOrderDto> =
    copy(items = items.associateBy { it.purchaseNo }.values
        .sortedWith(compareByDescending<PurchaseOrderDto> { TimeUtil.parse(it.submittedAt) }
            .thenByDescending { it.purchaseNo }))
