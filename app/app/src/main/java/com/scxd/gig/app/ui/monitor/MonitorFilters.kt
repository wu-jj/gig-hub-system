package com.scxd.gig.app.ui.monitor

import com.scxd.gig.app.core.constant.Labels
import com.scxd.gig.app.core.constant.Perm
import com.scxd.gig.app.core.util.TimeUtil
import com.scxd.gig.app.data.model.MonitorIssue
import com.scxd.gig.app.data.model.MonitorPerson
import com.scxd.gig.app.data.model.MonitorTask
import com.scxd.gig.app.data.model.UserVo
import com.scxd.gig.app.data.model.WorkflowRules
import java.time.Duration

internal val personStates = mapOf(
    "WORKING" to "在处理", "WAITING" to "待响应 / 待办", "BLOCKED" to "需协调",
    "IDLE" to "班内无在办", "OFF_SHIFT" to "非当班", "UNSCHEDULED" to "未排班"
)

internal val issueTypes = mapOf(
    "DECLINE" to "无法承接", "ASSIST" to "申请协助", "HANDOVER" to "待交接",
    "TIMEOUT" to "接单超时", "HELPER_APPROVAL" to "跨车间增援待审",
    "HELPER_INVALID" to "协作失效", "WAIT_CONFIRM" to "待验收", "MISSING_SHIFT" to "缺少排班",
    "UNANSWERED" to "待回应", "WAIT_COORDINATION" to "待协调"
)

/** 逾期和上报各自取自服务端，不按事项类型或下一次触发时间推断。 */
internal enum class Attention(val label: String) {
    ALL("全部"), OVERDUE("已逾期"), REPORTED("已上报"), MINE("我的待办"), UNASSIGNED("缺经办人")
}

internal fun MonitorIssue.matches(keyword: String, typeFilter: String, attention: Attention, userId: Long?): Boolean {
    if (typeFilter.isNotEmpty() && type != typeFilter) return false
    val query = keyword.trim()
    if (query.isNotEmpty() && !listOfNotNull(repairNo, summary, employeeName, handlerName, issueTypes[type])
            .any { it.contains(query, true) }) return false
    return when (attention) {
        Attention.ALL -> true
        Attention.OVERDUE -> overdue
        Attention.REPORTED -> level > 0
        Attention.MINE -> userId != null && handlerId == userId
        Attention.UNASSIGNED -> handlerId == null
    }
}

internal fun MonitorPerson.matches(keyword: String, stateFilter: String): Boolean {
    if (stateFilter.isNotEmpty() && stateFilter != state) return false
    val query = keyword.trim()
    return query.isEmpty() || name.contains(query, true) || roles.any { it.contains(query, true) } ||
        shiftLabel.contains(query, true) || tasks.any {
            it.bizNo.orEmpty().contains(query, true) || it.summary.orEmpty().contains(query, true) ||
                it.role.contains(query, true) || it.status.contains(query, true) ||
                Labels.auditBusinessType(it.bizType).contains(query, true)
        }
}

/** 使用服务端的班次判断，不能由在办状态反推人员是否当班。 */
internal fun MonitorPerson.shiftDescription(): String =
    (roles + shiftLabel + when {
        onShift -> listOf("当班")
        shiftLabel == "未排班" -> emptyList()
        else -> listOf("非当班")
    }).joinToString(" · ")

/** 脱敏协作的单号可能为空串，保留任务类型和可见时间，不补造单号。 */
internal fun MonitorTask.description(): String = listOfNotNull(
    Labels.auditBusinessType(bizType),
    bizNo?.takeIf { it.isNotBlank() },
    since?.let { "开始于 ${TimeUtil.displayShort(it)}" }
).joinToString(" · ")

/** 维护人改名或已移除时仍保留账号编号，避免把人工修改显示为系统默认。 */
internal fun WorkflowRules.revision(): String {
    val editor = updatedByName?.takeIf { it.isNotBlank() } ?: updatedBy?.let { "账号 #$it" }
    val detail = if (editor == null && updatedAt == null) "系统默认规则"
        else "${editor ?: "维护人未知"} · ${TimeUtil.display(updatedAt, "时间未知")}"
    return "版本 $version · $detail"
}

/** 只按快照时间计算已等待时长，下一次触发时间不参与推算。 */
internal fun elapsed(since: String?, asOf: String): String? {
    val start = TimeUtil.parse(since) ?: return null
    val end = TimeUtil.parse(asOf) ?: return null
    if (end < start) return null
    val minutes = Duration.between(start, end).toMinutes()
    return if (minutes == 0L) "不足 1 分钟" else TimeUtil.minutesText(minutes)
}

/** 监控查询不赋予工单详情权限。仅允许服务端明确可打开且具备对应详情权限的单据。 */
internal fun UserVo.canOpenOrder(type: String, no: String?, allowed: Boolean): Boolean =
    allowed && !no.isNullOrBlank() && when (type) {
        "REPAIR" -> hasPermission(Perm.REPAIR_DETAIL)
        "DEBUG" -> hasPermission(Perm.DEBUG_DETAIL)
        "PURCHASE" -> hasPermission(Perm.PURCHASE_DETAIL)
        else -> false
    }
