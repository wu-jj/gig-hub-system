package com.scxd.gig.debug.entity;

import com.scxd.gig.debug.enums.AssignType;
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
 * 派发批次。
 * 批次一经产生不可变更：重派追加新批次，旧批次保留；
 * 接单信息只允许首次写入，重复接单不改变首次接单时间。
 */
@Getter
@Entity
@Table(name = "debug_dispatch")
public class DebugDispatch {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 32)
    private String orderNo;

    /**
     * 派发批次，首次为 1，原单每次重派递增。
     */
    @Column(nullable = false)
    private Integer dispatchNo;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private AssignType assignType;

    @Column(nullable = false)
    private Long assigneeId;

    @Column(length = 200)
    private String assigneeSnapshot;

    /**
     * 候选范围依据：记录本次派发使用的合法候选集，随机抽取可复核。
     */
    @Column(length = 2000)
    private String candidateSnapshot;

    @Column(nullable = false)
    private Long dispatchedBy;

    @Column(length = 200)
    private String dispatchedSnapshot;

    @Column(nullable = false)
    private LocalDateTime dispatchedAt;

    private Long acceptedBy;

    private LocalDateTime acceptedAt;

    @Column(length = 32)
    private String operationNo;

    protected DebugDispatch() {
    }

    public static DebugDispatch of(String orderNo,
                                   Integer dispatchNo,
                                   AssignType assignType,
                                   Long assigneeId,
                                   String assigneeSnapshot,
                                   String candidateSnapshot,
                                   Long dispatchedBy,
                                   String dispatchedSnapshot,
                                   LocalDateTime dispatchedAt,
                                   String operationNo) {
        DebugDispatch dispatch = new DebugDispatch();
        dispatch.orderNo = orderNo;
        dispatch.dispatchNo = dispatchNo;
        dispatch.assignType = assignType;
        dispatch.assigneeId = assigneeId;
        dispatch.assigneeSnapshot = assigneeSnapshot;
        dispatch.candidateSnapshot = candidateSnapshot;
        dispatch.dispatchedBy = dispatchedBy;
        dispatch.dispatchedSnapshot = dispatchedSnapshot;
        dispatch.dispatchedAt = dispatchedAt;
        dispatch.operationNo = operationNo;
        return dispatch;
    }

    /**
     * 记录本批次接单。首次接单生效后不再变更，重复请求不改变接单时间。
     */
    public void markAccepted(Long operatorId, LocalDateTime acceptedAt) {
        if (null != this.acceptedAt) {
            return;
        }
        this.acceptedBy = operatorId;
        this.acceptedAt = acceptedAt;
    }
}
