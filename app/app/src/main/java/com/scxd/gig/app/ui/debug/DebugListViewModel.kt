package com.scxd.gig.app.ui.debug

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.scxd.gig.app.core.session.SessionStore
import com.scxd.gig.app.data.model.DebugOrderDto
import com.scxd.gig.app.data.model.DebugQueryBody
import com.scxd.gig.app.data.repository.DebugRepository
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
 * 调试单列表。
 *
 * 默认只看自己名下的单：现场调试员关心的是"我要干的活"，
 * 主任要看全车间时把"只看我的"关掉。
 */
class DebugListViewModel(
    private val repository: DebugRepository,
    private val sessionStore: SessionStore
) : ViewModel() {

    data class UiState(
        val list: PagedState<DebugOrderDto> = PagedState(),
        val status: String? = null,
        val keyword: String = "",
        val mineOnly: Boolean = true
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        load(1)
    }

    fun onStatusChange(status: String?) {
        _state.update { it.copy(status = status) }
        load(1)
    }

    fun onKeywordChange(keyword: String) {
        _state.update { it.copy(keyword = keyword) }
    }

    fun onMineOnlyChange(mineOnly: Boolean) {
        _state.update { it.copy(mineOnly = mineOnly) }
        load(1)
    }

    fun refresh() {
        load(1)
    }

    fun loadMore() {
        val list = _state.value.list
        if (!list.hasMore || list.loadingMore) return
        load(list.page + 1)
    }

    private fun load(page: Int) {
        val current = _state.value
        if (page > 1 && current.list.loadingMore) return

        viewModelScope.launch {
            _state.update {
                it.copy(list = if (page <= 1) it.list.refreshing() else it.list.loadingMore())
            }

            val body = DebugQueryBody(
                status = current.status,
                assigneeId = if (current.mineOnly) sessionStore.user?.userId else null,
                keyword = current.keyword.trim().takeIf { it.isNotEmpty() }
            )

            repository.query(body, page, PAGE_SIZE)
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
