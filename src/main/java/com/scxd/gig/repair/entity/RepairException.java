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
 * 维修异常与协作审批记录。
 * 员工只需选择动作，核实原因与处置结论由经办领导填写，超时升级不会重置首次报告时间。
 */
@Getter
@Entity
@Table(name = "repair_exception")
public class RepairException {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String exceptionNo;
    private String repairNo;
    private Long assignmentId;
    private String exceptionType;
    /** 定时任务触发时为空，区别于员工主动报告。 */
    private Long reportedBy;
    private LocalDateTime reportedAt;
    private Long handlerId;
    private String verifiedReason;
    private String resolutionType;
    private String resolutionNote;
    private Long resolvedBy;
    private LocalDateTime resolvedAt;
    private String status;

    protected RepairException() {
    }

    /** 新异常独立计时，不能用上一批次的提醒代替。 */
    public static RepairException report(String no, RepairAssignment assignment, String type, Long reporter,
                                         LocalDateTime now, Long handler) {
        RepairException problem = new RepairException();
        problem.exceptionNo = no;
        problem.repairNo = assignment.getRepairNo();
        problem.assignmentId = assignment.getId();
        problem.exceptionType = type;
        problem.reportedBy = reporter;
        problem.reportedAt = now;
        problem.handlerId = handler;
        problem.status = "OPEN";
        return problem;
    }

    public boolean isOpen() {
        return "OPEN".equals(status);
    }

    /** 升级只变更实际经办人，不补写任何核实结果。 */
    public void escalate(Long handlerId) {
        if (isOpen()) {
            this.handlerId = handlerId;
        }
    }

    /** 一次性归档核实和处理结果，后续动作不得重写历史。 */
    public void resolve(String action, String reason, String note, Long operator, LocalDateTime now, boolean cancelled) {
        if (!isOpen()) {
            throw new BusinessConflictException("异常已处理，请刷新工单");
        }
        this.verifiedReason = reason;
        this.resolutionType = action;
        this.resolutionNote = note;
        this.resolvedBy = operator;
        this.resolvedAt = now;
        this.status = cancelled ? "CANCELLED" : "RESOLVED";
    }
}
