package com.scxd.gig.app.data.model

import kotlinx.serialization.Serializable

/** 仅使用流程接口返回的车间范围，不能从基础资料自行补齐。 */
@Serializable
data class WorkflowWorkshop(val id: Long, val name: String, val factoryId: Long)

/** 同一车间同一时刻的人员和事项，等待时长按 asOf 计算。 */
@Serializable
data class WorkflowMonitor(
    val workshopId: Long,
    val workshopName: String,
    val asOf: String,
    val people: List<MonitorPerson>,
    val issues: List<MonitorIssue>
)

/** 班次与任务相互独立，非当班人员仍可能有尚未交接的工单。 */
@Serializable
data class MonitorPerson(
    val userId: Long,
    val name: String,
    val roles: List<String>,
    val shiftLabel: String,
    val shiftStart: String? = null,
    val shiftEnd: String? = null,
    val onShift: Boolean,
    val state: String,
    val tasks: List<MonitorTask>
)

/** 跨车间协作可能隐藏单号，是否可进入详情还需核对本机账号的详情权限。 */
@Serializable
data class MonitorTask(
    val bizType: String,
    val bizNo: String? = null,
    val summary: String? = null,
    val role: String,
    val status: String,
    val since: String? = null,
    val canOpen: Boolean = false
)

/** 同一维修单可以有多个事项，按 key 区分，不以单号合并。 */
@Serializable
data class MonitorIssue(
    val key: String,
    val repairNo: String,
    val summary: String,
    val type: String,
    val status: String,
    val employeeName: String? = null,
    val handlerId: Long? = null,
    val handlerName: String? = null,
    val since: String? = null,
    val deadline: String? = null,
    val level: Int,
    val overdue: Boolean,
    val canOpen: Boolean = false
)

/** 手机只展示规则及最近维护信息，即使具备 Web 维护权限也不提供写操作。 */
@Serializable
data class WorkflowRules(
    val workshopId: Long,
    val beforeShiftMinutes: Int,
    val receiptReminderMinutes: Int,
    val receiptTimeoutMinutes: Int,
    val confirmationTimeoutMinutes: Int,
    val escalationMinutes: Int,
    val handoverMinutes: Int,
    val version: Long,
    val updatedBy: Long? = null,
    val updatedByName: String? = null,
    val updatedAt: String? = null,
    val editable: Boolean
)
