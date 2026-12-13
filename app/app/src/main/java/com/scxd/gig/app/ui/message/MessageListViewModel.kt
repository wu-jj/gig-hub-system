package com.scxd.gig.app.ui.message

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.scxd.gig.app.core.util.TimeUtil
import com.scxd.gig.app.data.model.MessageDto
import com.scxd.gig.app.data.repository.NotificationRepository
import com.scxd.gig.app.ui.common.PagedState
import com.scxd.gig.app.ui.common.Tone
import com.scxd.gig.app.ui.common.failed
import com.scxd.gig.app.ui.common.loadingMore
import com.scxd.gig.app.ui.common.refreshing
import com.scxd.gig.app.ui.common.requestPage
import com.scxd.gig.app.ui.common.withPage
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 站内消息。
 *
 * 消息只告诉"发生了什么"，不构成数据授权：点开单据时仍按当前账号权限重新读详情，
 * 权限不够时会拿到 403，而不是靠消息里的单号绕过校验。
 */
class MessageListViewModel(
    private val repository: NotificationRepository
) : ViewModel() {

    data class UiState(
        val list: PagedState<MessageDto> = PagedState(),
        val unreadOnly: Boolean = false,
        val filters: MessageFilters = MessageFilters(),
        val marking: Boolean = false,
        val message: String? = null,
        val messageTone: Tone = Tone.INFO
    ) {
        val unreadOnPage: List<String>
            get() = list.items.filter { it.unread }.mapNotNull { it.messageNo }.distinct()
    }

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var loadJob: Job? = null

    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }

    fun onUnreadOnlyChange(unreadOnly: Boolean) {
        if (_state.value.unreadOnly == unreadOnly) return
        _state.update { it.copy(unreadOnly = unreadOnly, list = PagedState()) }
        load(1)
    }

    fun onFiltersChange(filters: MessageFilters) {
        if (_state.value.filters == filters) return
        _state.update { it.copy(filters = filters, list = PagedState()) }
        load(1)
    }

    fun refresh() = load(1, preservePages = true)

    fun loadMore() {
        val list = _state.value.list
        if (!list.hasMore || list.loading || list.loadingMore) return
        load(list.page + 1)
    }

    /** 打开一条消息时回执已读；失败只提示，不阻断跳转。 */
    fun markRead(messageNos: List<String>) {
        val targets = messageNos.filter { it.isNotBlank() }
        if (targets.isEmpty() || _state.value.marking) return

        viewModelScope.launch {
            _state.update { it.copy(marking = true, message = null) }
            repository.read(targets)
                .onSuccess { applyRead(targets) }
                .onFailure { error ->
                    _state.update {
                        it.copy(
                            marking = false,
                            message = error.message ?: "已读回执失败",
                            messageTone = Tone.WARNING
                        )
                    }
                }
        }
    }

    fun markPageRead() = markRead(_state.value.unreadOnPage)

    private fun applyRead(messageNos: List<String>) {
        val readAt = TimeUtil.nowIso()
        _state.update { current ->
            val unreadOnly = current.unreadOnly
            val items = current.list.items.mapNotNull { item ->
                val no = item.messageNo
                if (no == null || no !in messageNos) {
                    item
                } else if (unreadOnly) {
                    // 只看未读时，已读的条目继续留在列表里会与筛选条件矛盾。
                    null
                } else {
                    item.copy(readAt = readAt)
                }
            }
            current.copy(
                list = current.list.copy(items = items),
                marking = false,
                message = "已标记 ${messageNos.size} 条为已读",
                messageTone = Tone.SUCCESS
            )
        }
        // 已读后未读列表的分页边界前移，重新读取已展开范围，避免整页消失或漏掉下一页。
        if (_state.value.unreadOnly) refresh()
    }

    private fun load(page: Int, preservePages: Boolean = false) {
        val current = _state.value
        if (page > 1 && current.list.loadingMore) return

        loadJob?.cancel()
        _state.update {
            it.copy(list = if (page <= 1) it.list.refreshing() else it.list.loadingMore())
        }
        loadJob = viewModelScope.launch {
            val result = current.list.requestPage(page, PAGE_SIZE, preservePages) { number, size ->
                repository.messages(current.filters.toQuery(current.unreadOnly), number, size)
            }
            ensureActive()
            result.onSuccess { result ->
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
