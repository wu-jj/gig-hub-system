package com.scxd.gig.app.data.repository

import com.scxd.gig.app.core.session.AttachmentUploadOwner
import com.scxd.gig.app.data.local.pendingPhotoDatabaseName
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class OwnedPhotoFlowTest {

    @Test
    fun `切号时清零计数查询随本人账号收敛`() = runBlocking {
        val owner = MutableStateFlow<Long?>(1)
        val first = MutableStateFlow(1)
        val second = MutableStateFlow(2)
        val snapshots = Channel<Int>(Channel.UNLIMITED)
        val queries = mutableListOf<Long>()
        val job = launch {
            owner.observeOwnedPhotos(0) { userId ->
                queries.add(userId)
                if (userId == 1L) first else second
            }.collect { snapshots.send(it) }
        }

        try {
            withTimeout(5000) {
                assertEquals(0, snapshots.receive())
                assertEquals(1, snapshots.receive())
                owner.value = 2L
                assertEquals(0, snapshots.receive())
                assertEquals(2, snapshots.receive())
                first.value = 40
                second.value = 3
                assertEquals(3, snapshots.receive())
                assertEquals(listOf(1L, 2L), queries)
            }
        } finally {
            job.cancel()
        }
    }

    @Test
    fun `不同服务的同一用户使用独立照片库`() = runBlocking {
        val local = AttachmentUploadOwner("http://10.0.2.2:8078/", 1)
        val cloud = AttachmentUploadOwner("https://example.com/gig/", 1)
        val localDb = pendingPhotoDatabaseName(local.baseUrl)
        val cloudDb = pendingPhotoDatabaseName(cloud.baseUrl)
        assertNotEquals(localDb, cloudDb)
        assertNotEquals("gig-hub.db", localDb)
        assertNotEquals(localDb, pendingPhotoDatabaseName("http://10.0.2.2:8078/another/"))

        val owner = MutableStateFlow<AttachmentUploadOwner?>(local)
        val databases = mapOf(localDb to MutableStateFlow(listOf("本机草稿")), cloudDb to MutableStateFlow(listOf("云端草稿")))
        val snapshots = Channel<List<String>>(Channel.UNLIMITED)
        val job = launch {
            owner.observeOwnedPhotos(emptyList<String>()) { current ->
                databases.getValue(pendingPhotoDatabaseName(current.baseUrl))
            }.collect { snapshots.send(it) }
        }

        try {
            withTimeout(5000) {
                assertEquals(emptyList<String>(), snapshots.receive())
                assertEquals(listOf("本机草稿"), snapshots.receive())
                owner.value = cloud
                assertEquals(emptyList<String>(), snapshots.receive())
                assertEquals(listOf("云端草稿"), snapshots.receive())
                databases.getValue(localDb).value = listOf("本机新增草稿")
                owner.value = local
                assertEquals(emptyList<String>(), snapshots.receive())
                assertEquals(listOf("本机新增草稿"), snapshots.receive())
            }
        } finally {
            job.cancel()
        }
    }

    @Test
    fun `退出立即清空列表且停止旧账号数据`() = runBlocking {
        val owner = MutableStateFlow<Long?>(1)
        val records = MutableStateFlow(listOf("原账号草稿"))
        val snapshots = Channel<List<String>>(Channel.UNLIMITED)
        val job = launch {
            owner.observeOwnedPhotos(emptyList<String>()) { records }.collect { snapshots.send(it) }
        }

        try {
            withTimeout(5000) {
                assertEquals(emptyList<String>(), snapshots.receive())
                assertEquals(listOf("原账号草稿"), snapshots.receive())
                owner.value = null
                assertEquals(emptyList<String>(), snapshots.receive())
                records.value = listOf("旧账号发生更新")
                assertEquals(false, snapshots.tryReceive().isSuccess)
            }
        } finally {
            job.cancel()
        }
    }
}
