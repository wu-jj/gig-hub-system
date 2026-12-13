package com.scxd.gig.workflow.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 人员实际班次。上下班时间均为业务时区的完整日期时间，夜班按起班日归档。
 * 请假或调班时，代班人承担该时段的工作，保留原排班人便于追溯。
 */
@Getter
@Setter
@Entity
@Table(name = "employee_shift_schedule")
public class EmployeeShiftSchedule {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long employeeId;
    private Long workshopId;
    /** 只保存起班日，跨午夜的夜班不随下班日期变化。 */
    @Column(columnDefinition = "date", nullable = false)
    @Convert(converter = ShiftDateConverter.class)
    private LocalDate shiftDate;
    private String shiftType;
    private LocalDateTime startAt;
    private LocalDateTime endAt;
    private Long dutyLeaderId;
    private String attendanceStatus;
    private Long substituteId;

    /** 休息和无代班人的请假记录不进入派工候选。 */
    public Long workerId() {
        return "NORMAL".equals(attendanceStatus) ? employeeId : substituteId;
    }

    public boolean contains(LocalDateTime time) {
        return !time.isBefore(startAt) && time.isBefore(endAt);
    }
}
