package com.scxd.gig.app.ui.inspection

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.scxd.gig.app.data.model.InspectionHistoryDto
import com.scxd.gig.app.data.repository.DebugRepository
import com.scxd.gig.app.ui.common.PagedState
import com.scxd.gig.app.ui.common.failed
import com.scxd.gig.app.ui.common.loadingMore
import com.scxd.gig.app.ui.common.refreshing
import com.scxd.gig.app.ui.common.withPage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class InspectionHistoryViewModel(private val repository: DebugRepository) : ViewModel() {
    data class UiState(val result: String? = null, val list: PagedState<InspectionHistoryDto> = PagedState())

    private val _state = MutableStateFlow(UiState())
    val state = _state.asStateFlow()
    private var generation = 0

    fun selectResult(result: String?) {
        if (_state.value.result == result) return
        _state.value = UiState(result)
        refresh()
    }

    fun refresh() = load(1)

    fun loadMore() {
        val list = _state.value.list
        if (list.hasMore && !list.loading && !list.loadingMore) load(list.page + 1)
    }

    private fun load(page: Int) {
        val current = _state.value
        val request = ++generation
        _state.value = current.copy(list = if (page == 1) current.list.refreshing() else current.list.loadingMore())
        viewModelScope.launch {
            val response = repository.inspectionHistory(current.result, page, 20)
            if (request != generation) return@launch
            _state.value = current.copy(list = response.fold(
                onSuccess = { current.list.withPage(it, page) },
                onFailure = { current.list.failed(it.message ?: "读取检验记录失败", page) }
            ))
        }
    }
}
