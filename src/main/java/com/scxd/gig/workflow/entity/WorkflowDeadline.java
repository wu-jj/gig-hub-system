package com.scxd.gig.workflow.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/** 一次待触发的提醒或升级。来源编号分别指向派工、维修轮次或异常记录。 */
@Getter
@Setter
@Entity
@Table(name = "workflow_deadline")
public class WorkflowDeadline {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String bizType = "REPAIR";
    private String bizNo;
    private Long sourceId;
    private String taskType;
    private Long recipientId;
    private LocalDateTime triggerAt;
    private int escalationLevel;
    private LocalDateTime executedAt;
    private int retryCount;
    private String status = "PENDING";

    /** RECHECKED 表示查找或补齐负责人，不作为该层级已超时的依据。 */
    public enum Outcome { DONE, CANCELLED, RECHECKED }

    /** 执行结果与业务事件、消息在同一事务落库。 */
    public void finish(boolean valid, LocalDateTime now) {
        finish(valid ? Outcome.DONE : Outcome.CANCELLED, now);
    }

    public void finish(Outcome outcome, LocalDateTime now) {
        status = outcome.name();
        executedAt = now;
    }
}
