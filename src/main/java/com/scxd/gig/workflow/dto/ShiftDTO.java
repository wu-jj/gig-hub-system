package com.scxd.gig.workflow.dto;

import com.scxd.gig.workflow.entity.EmployeeShiftSchedule;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** 实际排班。shiftDate 为开班日期，跨午夜时 endAt 取次日时间。 */
public record ShiftDTO(Long id, @NotNull Long employeeId, @NotNull Long workshopId, @NotNull LocalDate shiftDate,
                       @NotBlank String shiftType, @NotNull LocalDateTime startAt, @NotNull LocalDateTime endAt,
                       @NotNull Long dutyLeaderId, @NotBlank String attendanceStatus, Long substituteId) {
    public static ShiftDTO of(EmployeeShiftSchedule shift) {
        return new ShiftDTO(shift.getId(), shift.getEmployeeId(), shift.getWorkshopId(), shift.getShiftDate(),
                shift.getShiftType(), shift.getStartAt(), shift.getEndAt(), shift.getDutyLeaderId(),
                shift.getAttendanceStatus(), shift.getSubstituteId());
    }

    /** 上周的休假、加班和临时代班只适用于当周，复制时使用原班次责任人。 */
    public ShiftDTO nextWeek() {
        return new ShiftDTO(null, employeeId, workshopId, shiftDate.plusWeeks(1), shiftType,
                startAt.plusWeeks(1), endAt.plusWeeks(1), dutyLeaderId,
                "REST".equals(attendanceStatus) ? "REST" : "NORMAL", null);
    }
}
