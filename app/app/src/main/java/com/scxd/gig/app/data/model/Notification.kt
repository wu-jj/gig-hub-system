package com.scxd.gig.app.data.model

import kotlinx.serialization.Serializable

/** 站内消息。打开消息后仍需按当前权限重新读取业务详情，消息本身不构成数据授权。 */
@Serializable
data class MessageDto(
    val messageNo: String? = null,
    val eventNo: String? = null,
    val type: String? = null,
    val title: String? = null,
    val summary: String? = null,
    val bizType: String? = null,
    val bizNo: String? = null,
    val roundNo: Int? = null,
    val version: Int? = null,
    val createdAt: String? = null,
    val readAt: String? = null,
    val pushStatus: String? = null,
    val pushAttempts: Int? = null,
    val pushError: String? = null
) {
    val unread: Boolean get() = readAt.isNullOrBlank()
}

/** 待办项。失效待办同样保留，便于追溯任务交接与来源。 */
@Serializable
data class TodoDto(
    val todoNo: String? = null,
    val ownerId: Long? = null,
    val type: String? = null,
    val bizType: String? = null,
    val bizNo: String? = null,
    val status: String? = null,
    val createdAt: String? = null,
    val closedAt: String? = null,
    val repairDispatchedAt: String? = null
)
