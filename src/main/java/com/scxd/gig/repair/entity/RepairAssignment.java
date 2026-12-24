package com.scxd.gig.repair.entity;

import com.scxd.gig.exception.BusinessConflictException;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;

import java.time.LocalDateTime;

/**
 * 维修派工批次。
 *
 * <p>主修和协作各占一个批次，按单号连续编号。改派、交接和换轮仅结束旧批次；
 * 到岗照片、本人回执和主任代记是三项独立证据，不能相互推断。</p>
 */
@Getter
@Entity
@Table(name = "repair_assignment")
public class RepairAssignment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String repairNo;
    private Integer roundNo;
    private Integer assignmentNo;
    private Long employeeId;
    /** 主修 MAIN、协作 HELPER。 */
    private String participantRole;
    /** 无有效排班时留空，提醒以派出时间为基准。 */
    private Long scheduleId;
    private Long assignedBy;
    private LocalDateTime assignedAt;
    /** 本人回执。主任代记开工也不能制造本人已接单的记录。 */
    private String receiptStatus;
    private LocalDateTime respondedAt;
    /** 实际开工时间；与轮次的首张到岗照时间分开保存。 */
    private LocalDateTime startedAt;
    private LocalDateTime endedAt;
    private String endReason;
    /** 待审批、待接单、已承接、已结束。 */
    private String status;

    protected RepairAssignment() {
    }

    /** 派工时固定人员与班次，外车间的协作邀请在审批通过前不启用。 */
    public static RepairAssignment dispatch(RepairOrder order, int number, Long employeeId, boolean helper,
                                            Long scheduleId, Long operatorId, LocalDateTime now, boolean approval) {
        RepairAssignment assignment = new RepairAssignment();
        assignment.repairNo = order.getRepairNo();
        assignment.roundNo = order.getCurrentRoundNo();
        assignment.assignmentNo = number;
        assignment.employeeId = employeeId;
        assignment.participantRole = helper ? "HELPER" : "MAIN";
        assignment.scheduleId = scheduleId;
        assignment.assignedBy = operatorId;
        assignment.assignedAt = now;
        assignment.receiptStatus = "PENDING";
        assignment.status = approval ? "WAIT_APPROVAL" : "PENDING";
        return assignment;
    }

    /** 仅为尚未排班的有效任务补录班次，不能重写已派出或已结束的历史班次。 */
    public void attachSchedule(Long scheduleId) {
        if (this.scheduleId == null && isEffective()) {
            this.scheduleId = scheduleId;
        }
    }

    public boolean isHelper() {
        return "HELPER".equals(participantRole);
    }

    /** 未批准的协作申请不授予维修员任何处理权。 */
    public boolean isEffective() {
        return "PENDING".equals(status) || "ACTIVE".equals(status);
    }

    /** 审批通过才开始计算应答时限。申请时间仍保存在异常单中。 */
    public void approve(LocalDateTime now, Long scheduleId) {
        if (!"WAIT_APPROVAL".equals(status)) {
            throw new BusinessConflictException("该协作申请已处理");
        }
        this.status = "PENDING";
        this.assignedAt = now;
        this.scheduleId = scheduleId;
    }

    /** 本人一次确认同时完成已收到和已承接。 */
    public void accept(LocalDateTime now) {
        if (!"PENDING".equals(status)) {
            throw new BusinessConflictException("派工批次已变更，不能重复接单");
        }
        this.receiptStatus = "ACCEPTED";
        this.respondedAt = now;
        this.status = "ACTIVE";
    }

    /** 仅未回应的派工允许拒接。已接单后即使尚未到岗，也须走交接流程。 */
    public void decline(LocalDateTime now) {
        if (!"PENDING".equals(status) || !isEffective() || startedAt != null || respondedAt != null) {
            throw new BusinessConflictException("当前批次不能再拒接，已接单请申请交接");
        }
        this.receiptStatus = "DECLINED";
        this.respondedAt = now;
        end(now, "DECLINE");
    }

    /** 原员返工沿用上一轮的承接关系，新一轮不伪造一次本人响应。 */
    public void continueWork() {
        this.status = "ACTIVE";
    }

    /** 主任核实后可代记实际开工，回执仍保留原状。 */
    public void start(LocalDateTime now, boolean proxy) {
        if (!isEffective() || (!proxy && !"ACTIVE".equals(status)) || startedAt != null) {
            throw new BusinessConflictException("当前批次不能开工");
        }
        this.startedAt = now;
        this.status = "ACTIVE";
    }

    /** 保留首次结束时间及原因，后续结单不得覆盖交接证据。 */
    public void end(LocalDateTime now, String reason) {
        if (endedAt == null) {
            this.endedAt = now;
            this.endReason = reason;
            this.status = "ENDED";
        }
    }
}
