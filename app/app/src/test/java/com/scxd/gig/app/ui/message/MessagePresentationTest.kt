package com.scxd.gig.app.ui.message

import com.scxd.gig.app.data.model.MessageDto
import com.scxd.gig.app.ui.common.PagedState
import org.junit.Assert.assertEquals
import org.junit.Test

/** 消息卡片缩写顺序与墨刀一致，已读回执只包含唯一的未读编号。 */
class MessagePresentationTest {
    @Test
    fun `标题同时命中多个关键词时采购和确认优先`() {
        assertEquals("采", messageIcon("采购到货确认"))
        assertEquals("确", messageIcon("确认检验结果"))
        assertEquals("检", messageIcon("调试待检"))
        assertEquals("单", messageIcon("维修派工"))
    }

    @Test
    fun `跨页重复消息不会重复回执`() {
        val unread = MessageDto(messageNo = "M1")
        val state = MessageListViewModel.UiState(list = PagedState(items = listOf(
            unread, unread, MessageDto(messageNo = "M2", readAt = "2026-12-10T12:00:00")
        )))
        assertEquals(listOf("M1"), state.unreadOnPage)
    }
}
