package com.scxd.gig.debug.entity;

import com.scxd.gig.debug.enums.InspectionResult;
import com.scxd.gig.debug.enums.RoundReasonType;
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
import java.util.List;

/**
 * 调试轮次与检验结论。
 * 轮次一经产生不删除、不覆盖：送检、领取、判定分别追加信息，
 * 同轮只产生一次有效结论，旧轮结论全部保留。
 */
@Getter
@Entity
@Table(name = "debug_round")
public class DebugRound {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 32)
    private String orderNo;

    @Column(nullable = false)
    private Integer roundNo;

    /**
     * 送检前记录建轮批次，送检时固化实际派发批次。后续返工或重派不改变已送检轮次。
     */
    @Column(nullable = false)
    private Integer dispatchNo;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private RoundReasonType reasonType;

    @Column(length = 1000)
    private String description;

    private Long submittedBy;

    @Column(length = 200)
    private String submittedSnapshot;

    private LocalDateTime submittedAt;

    private Long claimedBy;

    @Column(length = 200)
    private String claimedSnapshot;

    private LocalDateTime claimedAt;

    @Enumerated(EnumType.STRING)
    @Column(length = 16)
    private InspectionResult inspectionResult;

    private Long inspectedBy;

    @Column(length = 200)
    private String inspectedSnapshot;

    private LocalDateTime inspectedAt;

    @Column(length = 1000)
    private String inspectionRemark;

    @Column(length = 1000)
    private String correctionReason;

    private Integer relatedRoundNo;

    @Column(length = 32)
    private String operationNo;

    protected DebugRound() {
    }

    public static DebugRound of(String orderNo,
                                Integer roundNo,
                                Integer dispatchNo,
                                RoundReasonType reasonType,
                                String description,
                                String correctionReason,
                                Integer relatedRoundNo,
                                String operationNo) {
        DebugRound round = new DebugRound();
        round.orderNo = orderNo;
        round.roundNo = roundNo;
        round.dispatchNo = dispatchNo;
        round.reasonType = reasonType;
        round.description = description;
        round.correctionReason = correctionReason;
        round.relatedRoundNo = relatedRoundNo;
        round.operationNo = operationNo;
        return round;
    }

    /**
     * 记录送检。现场准备不足可在同轮内重派，批次取自已锁定并校验过的主单。
     */
    public void submit(Integer dispatchNo, Long operatorId, String snapshot, LocalDateTime submittedAt, String description) {
        if (null != this.submittedAt) {
            return;
        }
        this.dispatchNo = dispatchNo;
        this.submittedBy = operatorId;
        this.submittedSnapshot = snapshot;
        this.submittedAt = submittedAt;
        if (null != description) {
            this.description = description;
        }
    }

    /**
     * 历史轮次可能只保存了建轮批次。每次原单重派均记录在对应的现场反馈中，
     * 只采纳本单本轮送检前已处理的重派，不借用主单最新批次，也不回写原始反馈和轮次。
     */
    public Integer submissionDispatchNo(List<DebugFeedback> feedbacks) {
        if (!isSubmitted()) {
            return dispatchNo;
        }
        int actual = dispatchNo;
        for (DebugFeedback feedback : feedbacks) {
            if (orderNo.equals(feedback.getOrderNo()) && roundNo.equals(feedback.getRoundNo())
                    && Boolean.TRUE.equals(feedback.getHandled()) && feedback.getHandledAt() != null
                    && !feedback.getHandledAt().isAfter(submittedAt) && feedback.getReissuedDispatchNo() != null) {
                actual = Math.max(actual, feedback.getReissuedDispatchNo());
            }
        }
        return actual;
    }

    /**
     * 记录领取。首个成功者占有当前轮判定权，其余人当前轮不能判定。
     */
    public void claim(Long operatorId, String snapshot, LocalDateTime claimedAt) {
        if (null != this.claimedAt) {
            return;
        }
        this.claimedBy = operatorId;
        this.claimedSnapshot = snapshot;
        this.claimedAt = claimedAt;
    }

    /**
     * 固化检验结论。结论提交后不再变更，重复请求返回原结论。
     */
    public void inspect(InspectionResult result,
                        Long operatorId,
                        String snapshot,
                        LocalDateTime inspectedAt,
                        String remark) {
        if (null != this.inspectionResult) {
            return;
        }
        this.inspectionResult = result;
        this.inspectedBy = operatorId;
        this.inspectedSnapshot = snapshot;
        this.inspectedAt = inspectedAt;
        this.inspectionRemark = remark;
    }

    public boolean isClaimed() {
        return null != this.claimedBy;
    }

    public boolean isJudged() {
        return null != this.inspectionResult;
    }

    public boolean isSubmitted() {
        return null != this.submittedAt;
    }
}
