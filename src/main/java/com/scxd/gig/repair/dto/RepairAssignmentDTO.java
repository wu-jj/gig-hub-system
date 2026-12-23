package com.scxd.gig.repair.dto;

import com.scxd.gig.repair.entity.RepairAssignment;
import com.scxd.gig.workflow.entity.EmployeeShiftSchedule;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

/** 派工历史。本人响应时间、实际开工时间和结束时间均取该批次自身记录。 */
@Schema(description = "维修派工批次")
public record RepairAssignmentDTO(
        @Schema(description = "批次标识") Long id,
        @Schema(description = "单内派工序号") Integer assignmentNo,
        @Schema(description = "维修轮次") Integer roundNo,
        @Schema(description = "工作人员") Long employeeId,
        @Schema(description = "工作人员称呼") String employeeName,
        @Schema(description = "主修 MAIN 或协作 HELPER") String participantRole,
        @Schema(description = "排班标识") Long scheduleId,
        @Schema(description = "派工人") Long assignedBy,
        @Schema(description = "实际派出时间") LocalDateTime assignedAt,
        @Schema(description = "本人首次回执") String receiptStatus,
        @Schema(description = "本人首次响应时间") LocalDateTime respondedAt,
        @Schema(description = "本批次开工时间，含到岗照确认、旧版手动开工或领导代记") LocalDateTime startedAt,
        @Schema(description = "本次参与结束时间") LocalDateTime endedAt,
        @Schema(description = "结束原因") String endReason,
        @Schema(description = "派工状态") String status,
        @Schema(description = "该批次关联的执行班次，未排班或无法核对执行人时为空") ExecutionShift shift
) {
    public static RepairAssignmentDTO of(RepairAssignment item, String name, EmployeeShiftSchedule schedule) {
        // 排班可能已调整。不能把其他执行人的班次或请假信息带给工单查看人。
        ExecutionShift shift = schedule != null && item.getEmployeeId().equals(schedule.workerId())
                ? new ExecutionShift(schedule.getShiftType(), schedule.getStartAt(), schedule.getEndAt(),
                        !item.getEmployeeId().equals(schedule.getEmployeeId()))
                : null;
        return new RepairAssignmentDTO(item.getId(), item.getAssignmentNo(), item.getRoundNo(),
                item.getEmployeeId(), name, item.getParticipantRole(), item.getScheduleId(), item.getAssignedBy(),
                item.getAssignedAt(), item.getReceiptStatus(), item.getRespondedAt(), item.getStartedAt(),
                item.getEndedAt(), item.getEndReason(), item.getStatus(), shift);
    }

    /** 上下班均保留完整日期，不按起班日拼接夜班的结束时间。 */
    public record ExecutionShift(String shiftType, LocalDateTime startAt, LocalDateTime endAt, boolean substituted) {
    }
}
