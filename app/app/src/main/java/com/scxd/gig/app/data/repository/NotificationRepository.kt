package com.scxd.gig.app.data.repository

import com.scxd.gig.app.core.network.ApiClient
import com.scxd.gig.app.core.network.apiData
import com.scxd.gig.app.core.network.apiEmpty
import com.scxd.gig.app.data.model.MessageDto
import com.scxd.gig.app.data.model.MessageQueryBody
import com.scxd.gig.app.data.model.MessageReadRequest
import com.scxd.gig.app.data.model.PageQuery
import com.scxd.gig.app.data.model.PageResult
import com.scxd.gig.app.data.model.TodoDto
import com.scxd.gig.app.data.model.TodoQueryBody

/** 站内消息与待办。各账号只读取本人范围；打开消息后仍需按当前权限重新读取业务详情。 */
class NotificationRepository(private val apiClient: ApiClient) {

    private val service get() = apiClient.service

    suspend fun messages(body: MessageQueryBody, page: Int, size: Int): Result<PageResult<MessageDto>> =
        apiData { service.messageQuery(PageQuery(body, page, size)) }

    suspend fun unreadCount(): Result<Long> = apiData { service.unreadCount() }

    suspend fun read(messageNos: List<String>): Result<Unit> =
        apiEmpty { service.messageRead(MessageReadRequest(messageNos)) }

    suspend fun todos(body: TodoQueryBody, page: Int, size: Int): Result<PageResult<TodoDto>> =
        apiData { service.todoQuery(PageQuery(body, page, size)) }
}
