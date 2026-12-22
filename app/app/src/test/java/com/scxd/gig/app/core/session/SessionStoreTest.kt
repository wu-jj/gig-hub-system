package com.scxd.gig.app.core.session

import com.scxd.gig.app.BuildConfig
import com.scxd.gig.app.core.network.ApiService
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Test
import retrofit2.http.GET
import retrofit2.http.POST

class SessionStoreTest {

    /** 覆盖安装只恢复本环境的会话，避免将旧账号凭据发送到不同服务。 */
    @Test
    fun upgradeRejectsStaleSessionAndRestrictsCustomAddress() {
        val builtIn = BuildConfig.API_BASE_URL
        val other = "https://other.example.com/api/"
        assertTrue(SessionStore.canRestoreSession(builtIn, builtIn))
        assertFalse(SessionStore.canRestoreSession(null, builtIn))
        assertFalse(SessionStore.canRestoreSession(other, builtIn))
        assertEquals(BuildConfig.DEBUG, SessionStore.canRestoreSession(builtIn, other))
        assertEquals(if (BuildConfig.DEBUG) other else builtIn, SessionStore.loginBaseUrl(other))
    }

    /** 正式版登录不解析用户输入的服务地址，旧版本中的错误配置也不影响登录。 */
    @Test
    fun workshopReleaseIgnoresInvalidAddress() {
        assumeFalse(BuildConfig.DEBUG)
        assertEquals(BuildConfig.API_BASE_URL, SessionStore.loginBaseUrl("ftp://bad.example.com"))
    }

    /** 核对实际 Retrofit 声明，避免路径以斜杠开头时丢失网关前缀。 */
    @Test
    fun workshopReleasePreservesGatewayForLoginAndPhotos() {
        assumeFalse(BuildConfig.DEBUG)
        val base = SessionStore.normalizeBaseUrl("").toHttpUrl()
        assertEquals("https", base.scheme)
        assertEquals("/api/", base.encodedPath)
        val methods = ApiService::class.java.declaredMethods
        val login = methods.single { it.name == "login" }.getAnnotation(POST::class.java)!!.value
        val photo = methods.single { it.name == "attachmentContent" }.getAnnotation(GET::class.java)!!.value
        assertEquals("/api/login", base.resolve(login)?.encodedPath)
        assertEquals("/api/attachment/A1/content", base.resolve(photo.replace("{attachmentNo}", "A1"))?.encodedPath)
    }

    @Test
    fun emptyAddressRestoresBuildDefault() {
        assertEquals(BuildConfig.API_BASE_URL, SessionStore.normalizeBaseUrl(" "))
    }

    @Test
    fun normalizesEmulatorAddress() {
        assertEquals("http://10.0.2.2:8078/", SessionStore.normalizeBaseUrl(" 10.0.2.2:8078 "))
    }

    @Test
    fun preservesHttpsServicePath() {
        assertEquals("https://api.example.com/gig/", SessionStore.normalizeBaseUrl("https://api.example.com/gig"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsCredentialsInAddress() {
        SessionStore.normalizeBaseUrl("https://user:secret@api.example.com/")
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsUnsupportedScheme() {
        SessionStore.normalizeBaseUrl("ftp://api.example.com/")
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsQueryParametersInAddress() {
        SessionStore.normalizeBaseUrl("https://api.example.com/?route=gig")
    }
}
