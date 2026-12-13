package com.scxd.gig.app.ui.login

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.scxd.gig.app.core.session.SessionStore
import com.scxd.gig.app.data.model.UserVo
import com.scxd.gig.app.data.repository.AuthRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 登录。
 *
 * 服务地址允许在登录页改：现场设备的网络环境不固定，装机后可能需要改指向。
 * 登录失败原因原样透出，不吞掉 401/403。
 */
class LoginViewModel(
    private val authRepository: AuthRepository,
    private val sessionStore: SessionStore
) : ViewModel() {

    data class UiState(
        val username: String = "",
        val password: String = "",
        val baseUrl: String = "",
        val submitting: Boolean = false,
        val error: String? = null,
        val showServerConfig: Boolean = false
    ) {
        val canSubmit: Boolean
            get() = !submitting && username.isNotBlank() && password.isNotBlank()
    }

    private val _state = MutableStateFlow(UiState(baseUrl = sessionStore.baseUrl))
    val state: StateFlow<UiState> = _state.asStateFlow()

    fun onUsernameChange(value: String) {
        _state.update { it.copy(username = value, error = null) }
    }

    fun onPasswordChange(value: String) {
        _state.update { it.copy(password = value, error = null) }
    }

    fun onBaseUrlChange(value: String) {
        _state.update { it.copy(baseUrl = value) }
    }

    fun toggleServerConfig() {
        _state.update { it.copy(showServerConfig = !it.showServerConfig) }
    }

    fun login(onSuccess: (UserVo) -> Unit) {
        val current = _state.value
        if (!current.canSubmit) return

        viewModelScope.launch {
            _state.update { it.copy(submitting = true, error = null) }

            val baseUrl = try {
                SessionStore.normalizeBaseUrl(current.baseUrl)
            } catch (_: IllegalArgumentException) {
                _state.update { it.copy(submitting = false, error = "请输入有效的 HTTP(S) 服务地址") }
                return@launch
            }
            sessionStore.saveBaseUrl(baseUrl)

            val result = authRepository.login(current.username, current.password)
            result.fold(
                onSuccess = { user ->
                    // 登录成功后立刻清掉内存里的明文密码，避免后续被界面或日志带出。
                    _state.update { it.copy(submitting = false, password = "") }
                    onSuccess(user)
                },
                onFailure = { error ->
                    _state.update {
                        it.copy(submitting = false, error = error.message ?: "登录失败")
                    }
                }
            )
        }
    }
}
