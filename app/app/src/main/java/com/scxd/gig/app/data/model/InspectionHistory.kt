package com.scxd.gig.app.data.model

import kotlinx.serialization.Serializable

/** 每条记录代表一个已判定的调试轮次。 */
@Serializable
data class InspectionHistoryDto(
    val orderNo: String,
    val roundNo: Int,
    val result: String,
    val inspectedAt: String,
    val machineCode: String? = null,
    val productModel: String? = null,
    val processName: String? = null
)
