package com.scxd.gig.app.data.model

import kotlinx.serialization.Serializable

/** 日期组总数随列表筛选，待接单和待检验指标始终按主任所在车间统计。 */
@Serializable
data class WorkbenchGroupsDto(
    val total: Long,
    val groups: List<WorkbenchDateGroupDto>,
    val waitAcceptCount: Long,
    val waitInspectCount: Long,
    val activeCount: Long = 0,
    val prepCount: Long = 0
)

/** 当前筛选命中的单日工单总数，日期以 YYYY-MM-DD 返回。 */
@Serializable
data class WorkbenchDateGroupDto(
    val date: String,
    val count: Long
)

/** 单个日期组的工单页，nextCursor 为空表示已读完。 */
@Serializable
data class WorkbenchOrdersDto(
    val items: List<WorkbenchOrderDto>,
    val nextCursor: String? = null
)

/** 工作台工单摘要。调试优先取首次派单时间，未派取创建时间，维修取报修时间。 */
@Serializable
data class WorkbenchOrderDto(
    val type: String,
    val orderNo: String,
    val status: String,
    val groupedAt: String? = null,
    val groupDateSource: String? = null,
    val machineCode: String? = null,
    val machineName: String? = null,
    val productModel: String? = null,
    val processName: String? = null,
    val objectName: String? = null,
    val faultDescription: String? = null,
    val assigneeSnapshot: String? = null
)

/** 主任组合筛选，日期作用于分组，其他条件同时作用于分组与分页。 */
data class WorkbenchFilters(
    val from: String? = null,
    val to: String? = null,
    val machine: String? = null,
    val assigneeId: Long? = null,
    val process: String? = null,
    val preparationStatus: String? = null,
    val orderNo: String? = null,
    val product: String? = null,
    val faultType: String? = null
) {
    fun debugOnly(): Boolean = product != null || process != null || preparationStatus != null

    fun repairOnly(): Boolean = faultType != null

    fun withoutDebugFilters(): WorkbenchFilters = copy(product = null, process = null, preparationStatus = null)

    fun query(includeDateRange: Boolean): Map<String, String> = buildMap {
        if (includeDateRange) {
            from?.let { put("from", it) }
            to?.let { put("to", it) }
        }
        machine?.let { put("machine", it) }
        assigneeId?.let { put("assigneeId", it.toString()) }
        process?.let { put("process", it) }
        preparationStatus?.let { put("preparationStatus", it) }
        orderNo?.let { put("orderNo", it) }
        product?.let { put("product", it) }
        faultType?.let { put("faultType", it) }
    }
}
