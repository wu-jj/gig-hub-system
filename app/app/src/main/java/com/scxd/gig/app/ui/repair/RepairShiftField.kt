package com.scxd.gig.app.ui.repair

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.scxd.gig.app.core.util.TimeUtil
import com.scxd.gig.app.data.model.RepairShiftDto
import com.scxd.gig.app.data.repository.RepairRepository
import com.scxd.gig.app.ui.common.ChoiceDialog
import com.scxd.gig.app.ui.common.PickerField
import java.time.LocalDateTime
import java.time.ZoneId

/** 覆盖昨天开始的跨午夜班次及未来一周。自动匹配由派工接口按服务端实际时间决定。 */
internal suspend fun RepairRepository.dispatchShifts(workshopId: Long, employeeId: Long): Result<List<RepairShiftDto>> {
    val now = LocalDateTime.now(ZoneId.of("Asia/Shanghai"))
    val day = now.toLocalDate()
    return shifts(workshopId, day.minusDays(1).toString(), day.plusDays(7).toString()).map { rows ->
        rows.filter { it.isAssignable(employeeId, now) }.sortedBy { it.startAt }
    }
}

/** 请假、调班和休息时，仅允许实际替班人承接该班次。 */
internal fun RepairShiftDto.isAssignable(userId: Long, now: LocalDateTime): Boolean {
    val worker = if (attendanceStatus == "NORMAL") employeeId else substituteId
    return userId == worker && TimeUtil.parse(endAt)?.isAfter(now) == true
}

internal fun shiftTypeLabel(type: String): String = when (type) {
    "DAY" -> "白班"
    "NIGHT" -> "夜班"
    "TEMP" -> "临时班"
    "OVERTIME" -> "加班"
    else -> type
}

private fun shiftLabel(shift: RepairShiftDto?): String {
    if (shift == null) return "自动匹配当前或下一班次"
    return "${shiftTypeLabel(shift.shiftType)} · ${TimeUtil.display(shift.startAt)} 至 ${TimeUtil.display(shift.endAt)}"
}

/**
 * 只在主任明确指定本车间人员时显示。选人变化会取消上一次的排班加载，
 * 避免把原维修员的班次带给下一人。
 */
@Composable
internal fun RepairShiftField(
    workshopId: Long,
    employeeId: Long,
    selected: RepairShiftDto?,
    load: suspend (Long, Long) -> Result<List<RepairShiftDto>>,
    onSelect: (RepairShiftDto?) -> Unit
) {
    var open by remember(employeeId) { mutableStateOf(false) }
    var shifts by remember(workshopId, employeeId) { mutableStateOf<List<RepairShiftDto>?>(null) }
    var error by remember(workshopId, employeeId) { mutableStateOf<String?>(null) }
    LaunchedEffect(workshopId, employeeId) {
        load(workshopId, employeeId).onSuccess { shifts = it }.onFailure { error = it.message ?: "排班加载失败" }
    }

    PickerField(
        label = "执行班次",
        value = shiftLabel(selected),
        enabled = !shifts.isNullOrEmpty(),
        onClick = { open = true }
    )
    val note = when {
        error != null -> "排班暂时不可用，提交时自动匹配。$error"
        shifts == null -> "正在查询排班…"
        shifts.isNullOrEmpty() -> "近期未查到可选班次，请核实员工排班。"
        else -> null
    }
    if (note != null) Text(note, style = MaterialTheme.typography.bodySmall)

    if (open) {
        ChoiceDialog(
            title = "选择执行班次",
            options = listOf(null) + shifts.orEmpty(),
            selected = selected,
            label = ::shiftLabel,
            onSelect = { onSelect(it); open = false },
            onDismiss = { open = false }
        )
    }
}
