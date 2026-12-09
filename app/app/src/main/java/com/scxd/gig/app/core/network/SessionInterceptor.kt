package com.scxd.gig.app.core.network

import com.scxd.gig.app.core.session.SessionStore
import okhttp3.Interceptor
import okhttp3.Response

/**
 * 会话头与端类型处理。
 *
 * - 每个请求带 Authorization 会话 ID（后端 AuthorizationHeaderHttpSessionResolver 解析，兼容 Bearer 前缀）；
 * - 带 X-Client-Type: APP，后端据此校验账号可用端范围；
 * - 登录成功时后端把会话 ID 放在响应头 Authorization，这里回写本地；
 * - 除登录外的 401 立即清空本地会话并通知界面，不让失效会话继续产生失败请求。
 */
class SessionInterceptor(private val sessionStore: SessionStore) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val builder = request.newBuilder()
            .header("X-Client-Type", CLIENT_TYPE)
            .header("Accept", "application/json")

        val sessionId = sessionStore.sessionId
        if (!sessionId.isNullOrBlank()) {
            builder.header("Authorization", sessionId)
        }

        val response = chain.proceed(builder.build())

        response.header("Authorization")?.let { sessionStore.applyAuthorizationHeader(it) }

        if (response.code == 401 && !isLoginRequest(request.url.encodedPath)) {
            sessionStore.markUnauthorized()
        }
        return response
    }

    private fun isLoginRequest(path: String): Boolean = path.trimEnd('/').endsWith("/login")

    private companion object {
        const val CLIENT_TYPE = "APP"
    }
}
