package com.scxd.gig.app.data.model

import kotlinx.serialization.Serializable

/** 业务事件流水。occurredAt 为业务生效时间，receivedAt 为服务器接收时间，两者不混用。 */
@Serializable
data class AuditDto(
    val operationNo: String? = null,
    val businessType: String? = null,
    val businessNo: String? = null,
    val action: String? = null,
    val previousState: String? = null,
    val nextState: String? = null,
    val targetRecord: String? = null,
    val reason: String? = null,
    val detail: String? = null,
    val operatorId: Long? = null,
    val operatorSnapshot: String? = null,
    val occurredAt: String? = null,
    val receivedAt: String? = null,
    val requestId: String? = null,
    val newBizNo: String? = null
)
