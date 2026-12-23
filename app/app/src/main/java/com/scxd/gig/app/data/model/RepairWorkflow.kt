package com.scxd.gig.app.data.model

import kotlinx.serialization.Serializable

/**
 * 维修任务分配。每次改派、新一轮返工及新增协作各自保留记录。
 * 本人回执和实际开工分开显示，避免把主任代登记误当成员工本人操作。
 */
@Serializable
data class RepairAssignmentDto(
    val id: Long,
    val assignmentNo: Int? = null,
    val roundNo: Int? = null,
    val employeeId: Long,
    val employeeName: String? = null,
    val participantRole: String,
    val scheduleId: Long? = null,
    val assignedBy: Long? = null,
    val assignedAt: String? = null,
    val receiptStatus: String,
    val respondedAt: String? = null,
    val startedAt: String? = null,
    val endedAt: String? = null,
    val endReason: String? = null,
    val status: String,
    val shift: RepairExecutionShiftDto? = null
)

/** 工单仅返回该批次的执行时间，不依赖当前用户具备排班管理权限。 */
@Serializable
data class RepairExecutionShiftDto(
    val shiftType: String,
    val startAt: String,
    val endAt: String,
    val substituted: Boolean = false
)

/** 异常申请与核实结果。关联到原分配，交接后仍能追溯当时的责任人。 */
@Serializable
data class RepairExceptionDto(
    val exceptionNo: String,
    val assignmentId: Long? = null,
    val exceptionType: String,
    val reportedBy: Long? = null,
    val reportedAt: String? = null,
    val handlerId: Long? = null,
    val verifiedReason: String? = null,
    val resolutionType: String? = null,
    val resolutionNote: String? = null,
    val resolvedBy: Long? = null,
    val resolvedAt: String? = null,
    val canApprove: Boolean = false,
    val canResolve: Boolean = false,
    val status: String
)

/** 维修流转命令。由服务端根据登录人、原单版本和授权范围复核操作。 */
@Serializable
data class RepairWorkflowRequest(
    val requestId: String,
    val repairNo: String,
    val businessVersion: Int,
    val action: String,
    val reason: String? = null,
    val targetUserId: Long? = null,
    val scheduleId: Long? = null,
    val exceptionNo: String? = null
)

/** 派工时可选的班次。跨夜班次以完整起止时间展示。 */
@Serializable
data class RepairShiftDto(
    val id: Long,
    val employeeId: Long,
    val shiftType: String,
    val startAt: String,
    val endAt: String,
    val attendanceStatus: String,
    val substituteId: Long? = null
)
