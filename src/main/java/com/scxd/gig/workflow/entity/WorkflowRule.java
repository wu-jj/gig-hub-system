package com.scxd.gig.workflow.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 车间维修流程时限，单位为分钟。未维护的车间沿用原流程，查询时不落库。
 * 版本零表示尚未设置，首笔实质变更从版本一开始。
 */
@Getter
@Entity
@Table(name = "workflow_rule")
@NoArgsConstructor
public class WorkflowRule {
    @Id
    private Long workshopId;

    /** 上班前提醒、到岗后催办、未回应上报。 */
    private int beforeShiftMinutes = 10;
    private int receiptReminderMinutes = 15;
    private int receiptTimeoutMinutes = 30;

    /** 首次验收时限、协调及后续逐级上报间隔、班末提前交接时间。 */
    private int confirmationTimeoutMinutes = 30;
    private int escalationMinutes = 30;
    private int handoverMinutes = 15;

    private long version;
    private Long updatedBy;
    private LocalDateTime updatedAt;

    public static WorkflowRule defaults(Long workshopId) {
        WorkflowRule rule = new WorkflowRule();
        rule.workshopId = workshopId;
        return rule;
    }

    /** 在车间锁内执行，一次保存整体生效。未发生变化时不增加版本或生成操作记录。 */
    public boolean change(int before, int reminder, int timeout, int confirmation, int escalation, int handover,
                          Long operator, LocalDateTime now) {
        if (beforeShiftMinutes == before && receiptReminderMinutes == reminder && receiptTimeoutMinutes == timeout
                && confirmationTimeoutMinutes == confirmation && escalationMinutes == escalation
                && handoverMinutes == handover) return false;
        beforeShiftMinutes = before;
        receiptReminderMinutes = reminder;
        receiptTimeoutMinutes = timeout;
        confirmationTimeoutMinutes = confirmation;
        escalationMinutes = escalation;
        handoverMinutes = handover;
        updatedBy = operator;
        updatedAt = now.withNano(0);
        version++;
        return true;
    }
}
