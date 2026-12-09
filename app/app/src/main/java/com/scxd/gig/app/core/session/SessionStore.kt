package com.scxd.gig.app.core.session

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.scxd.gig.app.BuildConfig
import com.scxd.gig.app.data.model.UserVo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

private val Context.sessionDataStore by preferencesDataStore(name = "gig_session")

/**
 * 会话与身份缓存。
 *
 * 会话由后端 Spring Session Redis 维护，客户端只持有会话 ID。
 * 权限码只在登录响应里给出，/user/me 不返回权限，所以登录返回的 UserVo 必须落盘，
 * 否则冷启动后前端无法判断入口可见性（真正的权限判定仍在服务端每次请求时重新校验）。
 */
class SessionStore(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** 供 OkHttp 拦截器同步读取的会话 ID；空表示未登录。 */
    @Volatile
    var sessionId: String? = null
        private set

    /** 当前服务地址，可在登录页调整；必须以 / 结尾。 */
    @Volatile
    var baseUrl: String = BuildConfig.API_BASE_URL
        private set

    /** 最近一次登录返回的账号信息。 */
    @Volatile
    var user: UserVo? = null
        private set

    private val _unauthorized = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** 收到 401 时发出，界面据此清理登录态并回登录页。 */
    val unauthorized: SharedFlow<Unit> = _unauthorized

    val userFlow: Flow<UserVo?> = context.sessionDataStore.data.map { prefs ->
        prefs[KEY_USER]?.let { decodeUser(it) }
    }

    val baseUrlFlow: Flow<String> = context.sessionDataStore.data.map { prefs ->
        prefs[KEY_BASE_URL] ?: BuildConfig.API_BASE_URL
    }

    /** 启动时读一次，把缓存填上，避免首帧请求缺少会话头。 */
    suspend fun load() {
        val prefs = context.sessionDataStore.data.first()
        sessionId = prefs[KEY_SESSION_ID]
        baseUrl = prefs[KEY_BASE_URL] ?: BuildConfig.API_BASE_URL
        user = prefs[KEY_USER]?.let { decodeUser(it) }
    }

    suspend fun saveSession(sessionId: String, user: UserVo) {
        this.sessionId = sessionId
        this.user = user
        context.sessionDataStore.edit { prefs ->
            prefs[KEY_SESSION_ID] = sessionId
            prefs[KEY_USER] = json.encodeToString(UserVo.serializer(), user)
        }
    }

    suspend fun clearSession() {
        sessionId = null
        user = null
        context.sessionDataStore.edit { prefs ->
            prefs.remove(KEY_SESSION_ID)
            prefs.remove(KEY_USER)
        }
    }

    suspend fun saveBaseUrl(url: String) {
        val normalized = normalizeBaseUrl(url)
        baseUrl = normalized
        context.sessionDataStore.edit { prefs -> prefs[KEY_BASE_URL] = normalized }
    }

    /** 登录响应头带回会话 ID 时由拦截器调用，立即生效并异步落盘。 */
    fun applyAuthorizationHeader(header: String) {
        val id = header.removePrefix("Bearer ").removePrefix("bearer ").trim()
        if (id.isEmpty() || id == sessionId) return
        sessionId = id
        scope.launch {
            context.sessionDataStore.edit { prefs -> prefs[KEY_SESSION_ID] = id }
        }
    }

    /** 收到 401 时由拦截器调用：立即清空本地会话并通知界面。 */
    fun markUnauthorized() {
        sessionId = null
        user = null
        _unauthorized.tryEmit(Unit)
        scope.launch {
            context.sessionDataStore.edit { prefs ->
                prefs.remove(KEY_SESSION_ID)
                prefs.remove(KEY_USER)
            }
        }
    }

    private fun decodeUser(raw: String): UserVo? =
        runCatching { json.decodeFromString(UserVo.serializer(), raw) }.getOrNull()

    companion object {
        private val KEY_SESSION_ID: Preferences.Key<String> = stringPreferencesKey("session_id")
        private val KEY_USER: Preferences.Key<String> = stringPreferencesKey("user_json")
        private val KEY_BASE_URL: Preferences.Key<String> = stringPreferencesKey("base_url")

        /** 补齐协议与结尾斜杠，避免 Retrofit 因 baseUrl 不以 / 结尾直接抛错。 */
        fun normalizeBaseUrl(input: String): String {
            val trimmed = input.trim()
            if (trimmed.isEmpty()) return BuildConfig.API_BASE_URL
            val withScheme = if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                trimmed
            } else {
                "http://$trimmed"
            }
            return if (withScheme.endsWith("/")) withScheme else "$withScheme/"
        }
    }
}
