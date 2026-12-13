package com.scxd.gig.app.ui.debug

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.scxd.gig.app.core.constant.Perm
import com.scxd.gig.app.core.session.SessionStore
import com.scxd.gig.app.data.model.DebugOrderDto
import com.scxd.gig.app.data.model.DebugQueryBody
import com.scxd.gig.app.data.repository.CatalogRepository
import com.scxd.gig.app.data.repository.DebugRepository
import com.scxd.gig.app.ui.common.PagedState
import com.scxd.gig.app.ui.common.WorkerOrderListMode
import com.scxd.gig.app.ui.common.failed
import com.scxd.gig.app.ui.common.loadingMore
import com.scxd.gig.app.ui.common.refreshing
import com.scxd.gig.app.ui.common.requestPage
import com.scxd.gig.app.ui.common.withPage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 调试单列表。
 *
 * 默认只看自己名下的单：现场调试员关心的是"我要干的活"，
 * 主任要看全车间时把"只看我的"关掉。
 */
class DebugListViewModel(
    private val repository: DebugRepository,
    private val sessionStore: SessionStore,
    private val mode: WorkerOrderListMode = WorkerOrderListMode.GENERAL,
    private val catalogRepository: CatalogRepository
) : ViewModel() {

    data class UiState(
        val list: PagedState<DebugOrderDto> = PagedState(),
        val filters: DebugQueryBody = DebugQueryBody(),
        val people: Map<Long, String> = emptyMap(),
        val lines: Map<Long, String> = emptyMap(),
        val optionsError: String? = null,
        val status: String? = null,
        val keyword: String = "",
        val mineOnly: Boolean = true
    )

    private val _state = MutableStateFlow(UiState(status = mode.initialStatus))
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var generation = 0
    private var appliedQuery = DebugQueryBody()

    fun loadOptions() {
        val user = sessionStore.user ?: return
        viewModelScope.launch {
            val lines = user.workshopId?.takeIf { user.hasPermission(Perm.LINE_QUERY) }
                ?.let { catalogRepository.lines(it) }
            val people = if (mode == WorkerOrderListMode.GENERAL && user.hasPermission(Perm.DEBUG_CANDIDATES)) {
                repository.candidates()
            } else null
            _state.update { current ->
                current.copy(
                    lines = lines?.getOrNull().orEmpty().associate { it.id to it.name },
                    people = people?.getOrNull().orEmpty().mapNotNull { person ->
                        person.id?.let { it to person.displayLabel }
                    }.toMap(),
                    optionsError = (lines?.exceptionOrNull() ?: people?.exceptionOrNull())?.let { "候选读取失败：${it.message}" }
                )
            }
        }
    }

    fun applyFilters(filters: DebugQueryBody) {
        _state.update { it.copy(filters = filters, mineOnly = it.mineOnly && filters.assigneeId == null) }
        load(1)
    }

    fun onStatusChange(status: String?) {
        if (!mode.allowsStatus(status)) return
        _state.update { it.copy(status = status) }
        load(1)
    }

    fun onKeywordChange(keyword: String) {
        _state.update { it.copy(keyword = keyword) }
    }

    fun onMineOnlyChange(mineOnly: Boolean) {
        if (mode != WorkerOrderListMode.GENERAL) return
        _state.update { it.copy(mineOnly = mineOnly, filters = it.filters.copy(assigneeId = null)) }
        load(1)
    }

    fun refresh() {
        load(1)
    }

    /** 前台接单提醒沿用上次已提交的条件，不能把正在输入的关键词提前提交。 */
    fun refreshInbox() {
        if (mode == WorkerOrderListMode.INBOX) load(1, preservePages = true)
    }

    fun loadMore() {
        val list = _state.value.list
        if (!list.hasMore || list.loading || list.loadingMore) return
        load(list.page + 1)
    }

    private fun load(page: Int, preservePages: Boolean = false) {
        val current = _state.value
        if (page > 1 && (current.list.loading || current.list.loadingMore)) return
        val request = ++generation
        val body = if (page == 1 && !preservePages) current.query(mode, sessionStore.user?.userId) else appliedQuery
        val changed = body != appliedQuery
        appliedQuery = body
        _state.update {
            val list = if (changed) PagedState<DebugOrderDto>() else it.list
            it.copy(list = if (page <= 1) list.refreshing() else list.loadingMore())
        }

        viewModelScope.launch {
            val response = current.list.requestPage(page, PAGE_SIZE, preservePages) { number, size ->
                repository.query(body, number, size)
            }
            if (request != generation) return@launch
            response
                .onSuccess { result ->
                    _state.update { it.copy(list = it.list.withPage(result, page)) }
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
