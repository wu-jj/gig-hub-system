package com.scxd.gig.app.ui.common

import com.scxd.gig.app.data.model.PageResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InboxPagingTest {
    private val opened = PagedState(items = (1..40).toList(), page = 2, totalPages = 4, loaded = true)

    @Test
    fun `前台刷新保留两页并从第三页继续`() = runBlocking {
        val result = opened.requestPage(1, 20, preservePages = true) { page, size ->
            assertEquals(1, page)
            assertEquals(40, size)
            Result.success(PageResult((0..39).toList(), totalElements = 65, totalPages = 2))
        }.getOrThrow()
        val updated = opened.withPage(result, 1)
        assertEquals((0..39).toList(), updated.items)
        assertEquals(2, updated.page)
        assertEquals(4, updated.totalPages)
        assertTrue(updated.hasMore)
    }

    @Test
    fun `接单后页数减少按服务端剩余数量收缩`() = runBlocking {
        val result = opened.requestPage(1, 20, preservePages = true) { _, _ ->
            Result.success(PageResult(listOf(9), totalElements = 1, totalPages = 1))
        }.getOrThrow()
        val updated = opened.withPage(result, 1)
        assertEquals(listOf(9), updated.items)
        assertEquals(1, updated.page)
        assertFalse(updated.hasMore)
    }

    @Test
    fun `切换条件和加载更多保持常规页长`() = runBlocking {
        for (page in listOf(1, 3)) {
            opened.requestPage(page, 20, preservePages = page != 1) { number, size ->
                assertEquals(page, number)
                assertEquals(20, size)
                Result.success(PageResult())
            }
        }
    }
}
