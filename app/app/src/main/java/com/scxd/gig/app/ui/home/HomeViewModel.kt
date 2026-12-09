package com.scxd.gig.app.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.scxd.gig.app.core.constant.Perm
import com.scxd.gig.app.core.session.SessionStore
import com.scxd.gig.app.data.model.TodoQueryBody
import com.scxd.gig.app.data.model.UserVo
import com.scxd.gig.app.data.repository.AttachmentRepository
import com.scxd.gig.app.data.repository.NotificationRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 工作台。
 *
 * 只做两件事：告诉当前账号是谁，以及把该账号有权限的入口摆出来。
 * 未读消息、待办与待同步照片的数量是提示信息，取不到时只提示错误，不影响其他入口使用。
 */
class HomeViewModel(
    private val sessionStore: SessionStore,
    private val notificationRepository: NotificationRepository,
    private val attachmentRepository: AttachmentRepository
) : ViewModel() {

    data class UiState(
        val user: UserVo? = null,
        val unreadMessages: Long = 0,
        val pendingTodos: Long = 0,
        val pendingPhotos: Int = 0,
        val refreshing: Boolean = false,
        val error: String? = null
    )

    private val _state = MutableStateFlow(UiState(user = sessionStore.user))
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        // 待同步照片数走本地库，不依赖网络，弱网下也要能看清还有多少凭证没传上去。
        viewModelScope.launch {
            attachmentRepository.observePendingCount().collect { count ->
                _state.update { it.copy(pendingPhotos = count) }
            }
        }
        refresh()
    }

    fun refresh() {
        val user = sessionStore.user ?: return
        viewModelScope.launch {
            _state.update { it.copy(user = user, refreshing = true, error = null) }

            var failure: String? = null

            // 无权限就不请求：拿到 403 再展示"无权限"对用户没有意义。
            if (user.hasPermission(Perm.MESSAGE_QUERY)) {
                notificationRepository.unreadCount()
                    .onSuccess { count -> _state.update { it.copy(unreadMessages = count) } }
                    .onFailure { failure = it.message }
            }
            if (user.hasPermission(Perm.TODO_QUERY)) {
                notificationRepository.todos(TodoQueryBody(status = TODO_PENDING), 1, 1)
                    .onSuccess { page -> _state.update { it.copy(pendingTodos = page.totalElements) } }
                    .onFailure { if (failure == null) failure = it.message }
            }

            _state.update { it.copy(refreshing = false, error = failure) }
        }
    }

    private companion object {
        const val TODO_PENDING = "PENDING"
    }
}
