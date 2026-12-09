package com.scxd.gig.app.core.network

import com.scxd.gig.app.BuildConfig
import com.scxd.gig.app.core.session.SessionStore
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit

/**
 * Retrofit 客户端。
 *
 * 服务地址允许在登录页调整，所以这里按 baseUrl 缓存实例：地址变了才重建，
 * 避免每次请求都新建连接池。
 */
class ApiClient(private val sessionStore: SessionStore) {

    /**
     * 序列化配置。
     * - ignoreUnknownKeys：后端新增字段时不因客户端未同步而整包解析失败；
     * - explicitNulls=false：可选字段为 null 时直接省略，不发空串，避免与 @NotBlank 冲突；
     * - coerceInputValues：后端把字段回成 null 时回落到默认值，避免非空字段解析崩溃。
     */
    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = true
        isLenient = true
        coerceInputValues = true
    }

    private val okHttp: OkHttpClient = OkHttpClient.Builder()
        .addInterceptor(SessionInterceptor(sessionStore))
        .apply {
            if (BuildConfig.DEBUG) {
                // 只记请求行与状态码，不记请求体与会话头，避免把密码和会话 ID 写进日志。
                addInterceptor(
                    HttpLoggingInterceptor().apply {
                        level = HttpLoggingInterceptor.Level.BASIC
                        redactHeader("Authorization")
                    }
                )
            }
        }
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    @Volatile
    private var builtBaseUrl: String? = null

    @Volatile
    private var builtService: ApiService? = null

    val service: ApiService
        get() {
            val base = sessionStore.baseUrl
            val current = builtService
            if (current != null && builtBaseUrl == base) return current
            return synchronized(this) {
                val again = builtService
                if (again != null && builtBaseUrl == base) {
                    again
                } else {
                    val created = Retrofit.Builder()
                        .baseUrl(base)
                        .client(okHttp)
                        .addConverterFactory(json.asConverterFactory(JSON_MEDIA_TYPE))
                        .build()
                        .create(ApiService::class.java)
                    builtBaseUrl = base
                    builtService = created
                    created
                }
            }
        }

    private companion object {
        val JSON_MEDIA_TYPE = "application/json".toMediaType()
    }
}
