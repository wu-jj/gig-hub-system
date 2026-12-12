package com.scxd.gig.app.core.session

import com.scxd.gig.app.BuildConfig
import org.junit.Assert.assertEquals
import org.junit.Test

class SessionStoreTest {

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
