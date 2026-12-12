package com.scxd.gig.audit.entity;

import com.scxd.gig.audit.command.AuditCommand;
import com.scxd.gig.audit.enums.AuditBusinessType;
import com.scxd.gig.security.authorization.OperatorContext;
import com.scxd.gig.util.TimeUtil;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;

import java.time.LocalDateTime;

/**
 * 业务事件流水。
 * append-only：只提供新增入口，任何角色都不能修改或删除已登记的事件。
 * 操作时身份以快照保存，后续账号改名、换岗或停用都不影响历史记录的可追溯性。
 */
@Getter
@Entity
@Table(name = "biz_event")
public class BizEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 32)
    private String operationNo;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AuditBusinessType businessType;

    @Column(nullable = false, length = 32)
    private String businessNo;

    @Column(nullable = false, length = 40)
    private String action;

    @Column(length = 20)
    private String previousState;

    @Column(length = 20)
    private String nextState;

    @Column(length = 64)
    private String targetRecord;

    @Column(length = 1000)
    private String reason;

    @Column(length = 2000)
    private String detail;

    private Long operatorId;

    /** 代记时保留被代理人，实际操作人始终取当前登录身份。 */
    private Long onBehalfOfId;

    @Column(length = 24)
    private String actionSource;

    @Column(length = 200)
    private String operatorSnapshot;

    @Column(nullable = false)
    private LocalDateTime occurredAt;

    @Column(nullable = false)
    private LocalDateTime receivedAt;

    @Column(length = 64)
    private String requestId;

    @Column(length = 32)
    private String newBizNo;

    protected BizEvent() {
    }

    public static BizEvent of(String operationNo, AuditCommand command, OperatorContext operator) {
        LocalDateTime receivedAt = TimeUtil.now();
        BizEvent event = new BizEvent();
        event.operationNo = operationNo;
        event.businessType = command.businessType();
        event.businessNo = command.businessNo();
        event.action = command.action();
        event.previousState = command.previousState();
        event.nextState = command.nextState();
        event.targetRecord = command.targetRecord();
        event.reason = command.reason();
        event.detail = command.detail();
        event.operatorId = operator == null ? null : operator.userId();
        event.operatorSnapshot = operator == null ? null : operator.snapshot();
        event.onBehalfOfId = command.onBehalfOfId();
        event.actionSource = operator == null ? "SYSTEM"
                : command.actionSource() == null ? operator.clientType() : command.actionSource();
        event.occurredAt = command.occurredAt() == null ? receivedAt : command.occurredAt();
        event.receivedAt = receivedAt;
        event.requestId = command.requestId();
        event.newBizNo = command.newBizNo();
        return event;
    }
}
