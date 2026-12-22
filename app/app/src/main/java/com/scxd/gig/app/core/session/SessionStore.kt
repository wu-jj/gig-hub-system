package com.scxd.gig.app.core.session

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.scxd.gig.app.BuildConfig
import com.scxd.gig.app.core.constant.Perm
import com.scxd.gig.app.data.model.UserVo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl

/** 本地照片同时归属服务与账号。 */
data class AttachmentUploadOwner(val baseUrl: String, val userId: Long)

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

    /** 会话头和值对应的账号一起读取，避免切号时混用。 */
    private data class Identity(
        val baseUrl: String = buildBaseUrl,
        val sessionId: String? = null,
        val user: UserVo? = null
    )
    private val identity = MutableStateFlow(Identity())

    /** 供 OkHttp 拦截器同步读取的会话 ID；空表示未登录。 */
    val sessionId: String? get() = identity.value.sessionId

    /** 当前服务地址以 / 结尾，只有调试版允许在登录页调整。 */
    val baseUrl: String get() = identity.value.baseUrl

    /** 最近一次登录返回的账号信息。 */
    val user: UserVo? get() = identity.value.user

    private val _unauthorized = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** 收到 401 时发出，界面据此清理登录态并回登录页。 */
    val unauthorized: SharedFlow<Unit> = _unauthorized

    val userFlow: Flow<UserVo?> = identity.map { it.user.takeIf { _ -> it.sessionId != null } }.distinctUntilChanged()

    private fun Identity.photoOwner(): AttachmentUploadOwner? =
        user?.userId?.takeIf { sessionId != null }?.let { AttachmentUploadOwner(baseUrl, it) }

    internal val photoOwner: AttachmentUploadOwner? get() = identity.value.photoOwner()
    internal val photoOwnerFlow = identity.map { it.photoOwner() }.distinctUntilChanged()

    private fun Identity.legacyPhotoOwner(): Pair<AttachmentUploadOwner, String>? {
        val owner = photoOwner() ?: return null
        val currentUser = user ?: return null
        if (!currentUser.hasPermission(Perm.ATTACHMENT_UPLOAD)) return null
        return owner to currentUser.displayLabel.takeIf { it.isNotBlank() }.orEmpty()
    }

    internal val legacyPhotoOwner get() = identity.value.legacyPhotoOwner()
    internal val legacyPhotoOwnerFlow = identity.map { it.legacyPhotoOwner() }.distinctUntilChanged()

    /** 补传请求排队期间若服务或账号已切换，旧请求不能使用新会话。 */
    internal fun attachmentSessionId(owner: AttachmentUploadOwner): String? =
        identity.value.let { current ->
            current.sessionId?.takeIf {
                current.photoOwner() == owner && current.user?.hasPermission(Perm.ATTACHMENT_UPLOAD) == true
            }
        }

    internal fun sessionIdFor(baseUrl: String): String? =
        identity.value.let { current -> current.sessionId.takeIf { current.baseUrl == baseUrl } }

    /** 构建默认值变更时弃用旧地址和会话，使升级安装也能切换服务。 */
    suspend fun load() {
        val prefs = context.sessionDataStore.data.first()
        val savedBaseUrl = prefs[KEY_BASE_URL] ?: buildBaseUrl
        // 车间版不可沿用调试地址，更不能把原有会话发送到其他服务器。
        if (!canRestoreSession(prefs[KEY_BUILD_BASE_URL], savedBaseUrl)) {
            identity.value = Identity()
            context.sessionDataStore.edit {
                it.remove(KEY_BASE_URL)
                it.remove(KEY_SESSION_ID)
                it.remove(KEY_USER)
                it[KEY_BUILD_BASE_URL] = buildBaseUrl
            }
            return
        }
        identity.value = Identity(
            savedBaseUrl,
            prefs[KEY_SESSION_ID],
            prefs[KEY_USER]?.let { decodeUser(it) }
        )
    }

    suspend fun saveSession(baseUrl: String, sessionId: String, user: UserVo): Boolean {
        val current = identity.value
        if (current.baseUrl != baseUrl || current.sessionId != sessionId ||
            !identity.compareAndSet(current, current.copy(user = user))) return false
        context.sessionDataStore.edit { prefs ->
            if (identity.value.baseUrl == baseUrl && this.sessionId == sessionId) {
                prefs[KEY_SESSION_ID] = sessionId
                prefs[KEY_USER] = json.encodeToString(UserVo.serializer(), user)
            }
        }
        return identity.value.baseUrl == baseUrl && this.sessionId == sessionId
    }

    suspend fun clearSession() {
        identity.update { Identity(baseUrl = it.baseUrl) }
        context.sessionDataStore.edit { prefs ->
            if (sessionId == null) {
                prefs.remove(KEY_SESSION_ID)
                prefs.remove(KEY_USER)
            }
        }
    }

    /** 调试版切换服务时同步清空旧会话，车间版始终沿用打包时的地址。 */
    internal suspend fun saveBaseUrl(url: String) {
        val normalized = loginBaseUrl(url)
        if (normalized == baseUrl) return
        identity.value = Identity(baseUrl = normalized)
        context.sessionDataStore.edit { prefs ->
            prefs[KEY_BUILD_BASE_URL] = buildBaseUrl
            prefs[KEY_BASE_URL] = normalized
            prefs.remove(KEY_SESSION_ID)
            prefs.remove(KEY_USER)
        }
    }

    /** 登录响应头带回会话 ID 时由拦截器调用，立即生效并异步落盘。 */
    fun applyAuthorizationHeader(baseUrl: String, header: String, requestSessionId: String?) {
        val id = header.removePrefix("Bearer ").removePrefix("bearer ").trim()
        val current = identity.value
        if (current.baseUrl != baseUrl || id.isEmpty() || id == current.sessionId || current.sessionId != requestSessionId) return
        if (!identity.compareAndSet(current, current.copy(sessionId = id))) return
        scope.launch {
            context.sessionDataStore.edit { prefs ->
                if (sessionIdFor(baseUrl) == id) prefs[KEY_SESSION_ID] = id
            }
        }
    }

    /** 收到 401 时由拦截器调用：立即清空本地会话并通知界面。 */
    fun markUnauthorized(baseUrl: String, requestSessionId: String?) {
        val current = identity.value
        if (current.baseUrl != baseUrl || current.sessionId != requestSessionId ||
            !identity.compareAndSet(current, Identity(baseUrl = baseUrl))) return
        _unauthorized.tryEmit(Unit)
        scope.launch {
            context.sessionDataStore.edit { prefs ->
                if (this@SessionStore.baseUrl == baseUrl && sessionId == null) {
                    prefs.remove(KEY_SESSION_ID)
                    prefs.remove(KEY_USER)
                }
            }
        }
    }

    private fun decodeUser(raw: String): UserVo? =
        runCatching { json.decodeFromString(UserVo.serializer(), raw) }.getOrNull()

    companion object {
        private val buildBaseUrl = BuildConfig.API_BASE_URL.toHttpUrl().toString()
        private val KEY_SESSION_ID: Preferences.Key<String> = stringPreferencesKey("session_id")
        private val KEY_USER: Preferences.Key<String> = stringPreferencesKey("user_json")
        private val KEY_BASE_URL: Preferences.Key<String> = stringPreferencesKey("base_url")

        private val KEY_BUILD_BASE_URL = stringPreferencesKey("build_base_url")

        /** 构建地址变化或车间版残留其他服务的会话时，必须重新登录。 */
        internal fun canRestoreSession(previousBuild: String?, saved: String): Boolean =
            previousBuild == buildBaseUrl && (BuildConfig.DEBUG || saved == buildBaseUrl)

        /** 车间版忽略手动输入，即使旧界面保留了调试地址也不会发往该地址。 */
        internal fun loginBaseUrl(input: String): String =
            if (BuildConfig.DEBUG) normalizeBaseUrl(input) else buildBaseUrl

        /** 补齐协议与结尾斜杠，避免 Retrofit 因 baseUrl 不以 / 结尾直接抛错。 */
        fun normalizeBaseUrl(input: String): String {
            val trimmed = input.trim()
            if (trimmed.isEmpty()) return buildBaseUrl
            val withScheme = if ("://" in trimmed) trimmed else "http://$trimmed"
            val url = (withScheme.trimEnd('/') + "/").toHttpUrl()
            require(url.username.isEmpty() && url.password.isEmpty() && url.query == null && url.fragment == null) {
                "服务地址不能包含账号、查询参数或片段"
            }
            return url.toString()
        }
    }
}
