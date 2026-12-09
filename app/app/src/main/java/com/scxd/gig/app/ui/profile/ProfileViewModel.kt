package com.scxd.gig.app.ui.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.scxd.gig.app.core.session.SessionStore
import com.scxd.gig.app.data.model.UserVo
import com.scxd.gig.app.data.repository.AttachmentRepository
import com.scxd.gig.app.data.repository.AuthRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 当前身份与退出登录。
 *
 * 退出时无论服务端是否成功都清本地会话：后端 logoutUrl 缺前导斜杠，调用可能失败，
 * 不能因为这个把用户卡在登录态。
 * 本地待同步照片按账号归属保留，换号后不会补传别人名下的凭证。
 */
class ProfileViewModel(
    private val authRepository: AuthRepository,
    private val sessionStore: SessionStore,
    private val attachmentRepository: AttachmentRepository
) : ViewModel() {

    data class UiState(
        val user: UserVo? = null,
        val baseUrl: String = "",
        val pendingPhotos: Int = 0,
        val loggingOut: Boolean = false,
        val showPermissions: Boolean = false
    )

    private val _state = MutableStateFlow(
        UiState(user = sessionStore.user, baseUrl = sessionStore.baseUrl)
    )
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            attachmentRepository.observePendingCount().collect { count ->
                _state.update { it.copy(pendingPhotos = count) }
            }
        }
    }

    fun togglePermissions() {
        _state.update { it.copy(showPermissions = !it.showPermissions) }
    }

    fun logout(onDone: () -> Unit) {
        if (_state.value.loggingOut) return
        viewModelScope.launch {
            _state.update { it.copy(loggingOut = true) }
            authRepository.logout()
            _state.update { it.copy(loggingOut = false) }
            onDone()
        }
    }
}
