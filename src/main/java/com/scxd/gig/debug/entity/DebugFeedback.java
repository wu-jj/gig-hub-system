package com.scxd.gig.debug.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;

import java.time.LocalDateTime;

/**
 * 调试员现场准备不足反馈。
 * 反馈内容一经提交不可修改；主任处理后只追加处理信息，
 * 处理结果与重派批次一并可追溯。
 */
@Getter
@Entity
@Table(name = "debug_feedback")
public class DebugFeedback {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 32)
    private String feedbackNo;

    @Column(nullable = false, length = 32)
    private String orderNo;

    @Column(nullable = false)
    private Integer dispatchNo;

    @Column(nullable = false)
    private Integer roundNo;

    /**
     * 条件不足项，多选逗号分隔：清扫、机台、刀具、夹具、其他。
     */
    @Column(nullable = false, length = 500)
    private String items;

    @Column(nullable = false, length = 1000)
    private String description;

    @Column(nullable = false)
    private Long feedbackBy;

    @Column(length = 200)
    private String feedbackSnapshot;

    @Column(nullable = false)
    private LocalDateTime feedbackAt;

    @Column(nullable = false)
    private Boolean handled = Boolean.FALSE;

    private Long handledBy;

    private LocalDateTime handledAt;

    @Column(length = 1000)
    private String resolutionDescription;

    private Integer reissuedDispatchNo;

    @Column(length = 32)
    private String operationNo;

    protected DebugFeedback() {
    }

    public static DebugFeedback of(String feedbackNo,
                                   String orderNo,
                                   Integer dispatchNo,
                                   Integer roundNo,
                                   String items,
                                   String description,
                                   Long feedbackBy,
                                   String feedbackSnapshot,
                                   LocalDateTime feedbackAt,
                                   String operationNo) {
        DebugFeedback feedback = new DebugFeedback();
        feedback.feedbackNo = feedbackNo;
        feedback.orderNo = orderNo;
        feedback.dispatchNo = dispatchNo;
        feedback.roundNo = roundNo;
        feedback.items = items;
        feedback.description = description;
        feedback.feedbackBy = feedbackBy;
        feedback.feedbackSnapshot = feedbackSnapshot;
        feedback.feedbackAt = feedbackAt;
        feedback.handled = Boolean.FALSE;
        feedback.operationNo = operationNo;
        return feedback;
    }

    /**
     * 追加处理结果。已处理的反馈不再重复处理，只允许当前准备状态对应的处理生效。
     */
    public void markHandled(Long operatorId, LocalDateTime handledAt, String resolution, Integer reissuedDispatchNo) {
        if (Boolean.TRUE.equals(this.handled)) {
            return;
        }
        this.handled = Boolean.TRUE;
        this.handledBy = operatorId;
        this.handledAt = handledAt;
        this.resolutionDescription = resolution;
        this.reissuedDispatchNo = reissuedDispatchNo;
    }
}
