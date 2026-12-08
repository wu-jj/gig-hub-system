package com.scxd.gig.notification.entity;

import com.scxd.gig.audit.enums.AuditBusinessType;
import com.scxd.gig.notification.enums.MessageType;
import com.scxd.gig.notification.enums.PushStatus;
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
 * 站内消息。
 * 同一来源事件、同一接收人、同一类型只保留一条；消息内容不可修改，
 * 仅允许登记已读时间与推送回执，且已读不等于业务办结。
 */
@Getter
@Entity
@Table(name = "biz_message")
public class BizMessage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 32)
    private String messageNo;

    @Column(length = 32)
    private String eventNo;

    @Column(nullable = false)
    private Long recipientId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private MessageType type;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(length = 500)
    private String summary;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private AuditBusinessType bizType;

    @Column(length = 32)
    private String bizNo;

    private Integer roundNo;

    private Integer version;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    private LocalDateTime readAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PushStatus pushStatus;

    @Column(nullable = false)
    private Integer pushAttempts;

    @Column(length = 500)
    private String pushError;

    protected BizMessage() {
    }

    public static BizMessage of(String messageNo,
                                String eventNo,
                                Long recipientId,
                                MessageType type,
                                String title,
                                String summary,
                                AuditBusinessType bizType,
                                String bizNo,
                                Integer roundNo,
                                Integer version) {
        BizMessage message = new BizMessage();
        message.messageNo = messageNo;
        message.eventNo = eventNo;
        message.recipientId = recipientId;
        message.type = type;
        message.title = title;
        message.summary = summary;
        message.bizType = bizType;
        message.bizNo = bizNo;
        message.roundNo = roundNo;
        message.version = version;
        message.createdAt = TimeUtil.now();
        message.pushStatus = PushStatus.PENDING;
        message.pushAttempts = 0;
        return message;
    }

    /**
     * 登记已读。重复回执不改变首次已读时间，也不会重复扣减未读数。
     */
    public void markRead() {
        if (null == this.readAt) {
            this.readAt = TimeUtil.now();
        }
    }

    /**
     * 登记推送回执。推送失败保留站内消息，可重试。
     */
    public void markPushResult(PushStatus status, String error) {
        this.pushStatus = status;
        this.pushAttempts = (null == this.pushAttempts ? 0 : this.pushAttempts) + 1;
        this.pushError = error;
    }

    public boolean isRead() {
        return null != this.readAt;
    }
}
