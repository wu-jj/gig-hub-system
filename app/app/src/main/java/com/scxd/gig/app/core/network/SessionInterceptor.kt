package com.scxd.gig.app.core.network

import com.scxd.gig.app.core.session.SessionStore
import com.scxd.gig.app.core.session.AttachmentUploadOwner
import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException

internal class AttachmentSessionChanged : IOException("服务或账号已切换，或无附件上传权限")

/**
 * 会话头与端类型处理。
 *
 * - 每个请求带 Authorization 会话 ID（后端 AuthorizationHeaderHttpSessionResolver 解析，兼容 Bearer 前缀）；
 * - 带 X-Client-Type: APP，后端据此校验账号可用端范围；
 * - 登录成功时后端把会话 ID 放在响应头 Authorization，这里回写本地；
 * - 除登录外的 401 立即清空本地会话并通知界面，不让失效会话继续产生失败请求。
 */
class SessionInterceptor(
    private val sessionStore: SessionStore,
    private val baseUrl: String
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val owner = request.tag(AttachmentUploadOwner::class.java)
        if (owner != null && owner.baseUrl != baseUrl) throw AttachmentSessionChanged()
        if (sessionStore.baseUrl != baseUrl) {
            if (owner != null) throw AttachmentSessionChanged()
            throw IOException("服务地址已切换")
        }
        val builder = request.newBuilder()
            .header("X-Client-Type", CLIENT_TYPE)
            .header("Accept", "application/json")

        val sessionId = if (owner == null) {
            sessionStore.sessionIdFor(baseUrl)
        } else {
            sessionStore.attachmentSessionId(owner) ?: throw AttachmentSessionChanged()
        }
        if (!sessionId.isNullOrBlank()) {
            builder.header("Authorization", sessionId)
        }

        val response = chain.proceed(builder.build())

        if (response.code == 401 && !isLoginRequest(request.url.encodedPath)) {
            sessionStore.markUnauthorized(baseUrl, sessionId)
        } else {
            response.header("Authorization")?.let { sessionStore.applyAuthorizationHeader(baseUrl, it, sessionId) }
        }
        return response
    }

    private fun isLoginRequest(path: String): Boolean = path.trimEnd('/').endsWith("/login")

    private companion object {
        const val CLIENT_TYPE = "APP"
    }
}
