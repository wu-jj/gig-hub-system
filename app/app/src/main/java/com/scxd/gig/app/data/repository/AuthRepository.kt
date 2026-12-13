package com.scxd.gig.app.data.repository

import com.scxd.gig.app.core.network.ApiClient
import com.scxd.gig.app.core.network.ApiException
import com.scxd.gig.app.core.network.apiData
import com.scxd.gig.app.core.network.apiEmpty
import com.scxd.gig.app.core.session.SessionStore
import com.scxd.gig.app.data.model.LoginRequest
import com.scxd.gig.app.data.model.UserResponseDto
import com.scxd.gig.app.data.model.UserVo

/**
 * 认证与会话。
 *
 * 登录成功后后端通过响应头 Authorization 返回会话 ID，拦截器已回写到 SessionStore；
 * 这里只负责把登录返回的 UserVo 落盘，因为权限码只有登录响应才给。
 */
class AuthRepository(
    private val apiClient: ApiClient,
    private val sessionStore: SessionStore
) {

    val currentUser: UserVo? get() = sessionStore.user

    val isLoggedIn: Boolean get() = !sessionStore.sessionId.isNullOrBlank() && sessionStore.user != null

    suspend fun login(username: String, password: String): Result<UserVo> {
        val baseUrl = sessionStore.baseUrl
        val result = apiData { apiClient.service.login(LoginRequest(username.trim(), password)) }
        val user = result.getOrNull()
            ?: return Result.failure(result.exceptionOrNull() ?: ApiException(0, "登录失败"))

        val sessionId = sessionStore.sessionIdFor(baseUrl)
        if (sessionId.isNullOrBlank()) {
            // 会话 ID 缺失说明响应头被中间件吃掉，继续使用会让后续每个请求都 401。
            return Result.failure(ApiException(401, "未获取到会话标识，请检查服务端会话配置"))
        }
        if (!sessionStore.saveSession(baseUrl, sessionId, user)) {
            return Result.failure(ApiException(401, "登录会话已变更，请重新登录"))
        }
        return Result.success(user)
    }

    /**
     * 退出登录。
     * 后端 logoutUrl 配置缺少前导斜杠，调用可能失败；本地会话必须清掉，不能因此卡在登录态。
     */
    suspend fun logout(): Result<Unit> {
        val result = apiEmpty { apiClient.service.logout() }
        sessionStore.clearSession()
        return result
    }

    /** 校验当前会话是否仍然有效；只返回基础资料，权限仍以登录时缓存的 UserVo 为准。 */
    suspend fun verifySession(): Result<UserResponseDto> = apiData { apiClient.service.me() }
}
