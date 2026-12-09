package com.scxd.gig.app.ui.purchase

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.scxd.gig.app.core.session.SessionStore
import com.scxd.gig.app.data.model.PurchaseOrderDto
import com.scxd.gig.app.data.model.PurchaseQueryBody
import com.scxd.gig.app.data.repository.PurchaseRepository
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
    private val sessionStore: SessionStore
) : ViewModel() {

    data class UiState(
        val list: PagedState<PurchaseOrderDto> = PagedState(),
        val status: String? = null,
        val keyword: String = "",
        val latestOnly: Boolean = true,
        val mineOnly: Boolean = false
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

    fun onLatestOnlyChange(latestOnly: Boolean) {
        _state.update { it.copy(latestOnly = latestOnly) }
        load(1)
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

            val body = PurchaseQueryBody(
                status = current.status,
                requesterId = if (current.mineOnly) sessionStore.user?.userId else null,
                keyword = current.keyword.trim().takeIf { it.isNotEmpty() },
                latestOnly = current.latestOnly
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
