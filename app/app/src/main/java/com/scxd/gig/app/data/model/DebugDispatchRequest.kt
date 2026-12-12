package com.scxd.gig.app.data.model

import kotlinx.serialization.Serializable

/**
 * 五项准备已逐项确认时，一次业务请求创建调试单并派发。
 * requestId 用于幂等重试。指定派单传 assigneeId，随机派单由服务端从本车间候选中选择。
 */
@Serializable
data class DebugDispatchRequest(
    val requestId: String,
    val machineId: Long,
    val productId: Long,
    val processId: Long,
    val programDescription: String? = null,
    val expectedAt: String? = null,
    val remark: String? = null,
    val preparationDescription: String? = null,
    val machineCleaned: Boolean,
    val machineReady: Boolean,
    val toolsReady: Boolean,
    val fixturesReady: Boolean,
    val otherItemsReady: Boolean,
    val assignType: String,
    val assigneeId: Long? = null
)
