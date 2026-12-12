package com.scxd.gig.app.data.repository

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.scxd.gig.app.data.local.LegacyPhotoRecovery
import com.scxd.gig.app.data.local.PendingPhotoEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LegacyPhotoRecoveryTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val legacy = PendingPhotoEntity(
        clientRecordId = "record-1",
        bizType = "DEBUG",
        bizNo = "DEBUG-1",
        stage = "WORKSTATION",
        shotAt = "2026-12-11T12:00:00",
        ownerUserId = 1,
        ownerSnapshot = "调试员甲",
        filePath = "/photos/kept.jpg"
    )

    @Test
    fun legacyPhotoRequiresMatchingAccountAndSnapshot() {
        assertTrue(legacy.matchesLegacyOwner(1, "调试员甲"))
        assertFalse(legacy.matchesLegacyOwner(2, "调试员甲"))
        assertFalse(legacy.matchesLegacyOwner(1, "调试员乙"))
        assertFalse(legacy.copy(ownerSnapshot = null).matchesLegacyOwner(1, "调试员甲"))
    }

    @Test
    fun recoveryKeepsOriginalIdentityAndFileButRequiresManualRetry() {
        val recovered = legacy.forManualRecovery()

        assertEquals(legacy.copy(syncStatus = PendingPhotoEntity.STATUS_MANUAL), recovered)
        assertFalse(recovered.syncStatus in PendingPhotoEntity.RETRYABLE)
    }

    @Test
    fun savedDestinationRejectsSecondServiceAfterRestart() = runBlocking {
        val file = File(temporaryFolder.root, "recovery.preferences_pb")
        val firstJob = SupervisorJob()
        val first = LegacyPhotoRecovery(
            PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + firstJob)) { file }
        )
        try {
            assertTrue(first.reserve("record-1", "http://10.0.2.2:8078/"))
        } finally {
            firstJob.cancelAndJoin()
        }

        val restoredJob = SupervisorJob()
        val restored = LegacyPhotoRecovery(
            PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + restoredJob)) { file }
        )
        try {
            assertFalse(restored.reserve("record-1", "https://example.com/gig/"))
            assertTrue(restored.reserve("record-1", "http://10.0.2.2:8078/"))
        } finally {
            restoredJob.cancelAndJoin()
        }
    }

    @Test
    fun recoveryPreservesDefiniteRejection() {
        val rejected = legacy.copy(syncStatus = PendingPhotoEntity.STATUS_REJECTED, lastError = "轮次已变")

        assertEquals(rejected, rejected.forManualRecovery())
    }
}
