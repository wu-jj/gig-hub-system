package com.scxd.gig.app.ui.todo

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.scxd.gig.app.data.model.TodoDto
import com.scxd.gig.app.data.model.TodoQueryBody
import com.scxd.gig.app.data.repository.NotificationRepository
import com.scxd.gig.app.ui.common.PagedState
import com.scxd.gig.app.ui.common.failed
import com.scxd.gig.app.ui.common.loadingMore
import com.scxd.gig.app.ui.common.refreshing
import com.scxd.gig.app.ui.common.requestPage
import com.scxd.gig.app.ui.common.withPage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/**
 * 我的待办。
 *
 * 待办按单据归集，状态由业务动作推进，端侧不提供"手动完成"——
 * 点了待办只是打开对应单据，做完该做的动作后服务端才会把待办置为已处理。
 */
class TodoListViewModel(
    private val repository: NotificationRepository
) : ViewModel() {

    data class UiState(
        val list: PagedState<TodoDto> = PagedState(),
        val status: String? = STATUS_PENDING,
        val type: String? = null
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var loadJob: Job? = null

    fun onStatusChange(status: String?) {
        _state.update { it.copy(status = status) }
        load(1)
    }

    fun onTypeChange(type: String?) {
        _state.update { it.copy(type = type) }
        load(1)
    }

    fun refresh() = load(1, preservePages = true)

    fun loadMore() {
        val list = _state.value.list
        if (!list.hasMore || list.loading || list.loadingMore) return
        load(list.page + 1)
    }

    private fun load(page: Int, preservePages: Boolean = false) {
        val current = _state.value
        if (page > 1 && current.list.loadingMore) return

        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _state.update {
                it.copy(list = if (page <= 1) it.list.refreshing() else it.list.loadingMore())
            }

            val body = TodoQueryBody(status = current.status, type = current.type)
            val response = current.list.requestPage(page, PAGE_SIZE, preservePages) { number, size ->
                repository.todos(body, number, size)
            }
            ensureActive()
            response.onSuccess { result ->
                _state.update { it.copy(list = it.list.withPage(result, page)) }
            }.onFailure { error ->
                _state.update {
                    it.copy(list = it.list.failed(error.message ?: "加载失败", page))
                }
            }
        }
    }

    companion object {
        const val STATUS_PENDING = "PENDING"
        const val STATUS_DONE = "DONE"
        const val STATUS_INVALID = "INVALID"

        private const val PAGE_SIZE = 20
    }
}
