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
     * 本轮产生时的派发批次；原单重派不修改已产生轮次的批次归属。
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
     * 记录送检。已送检的轮次不重复送检，不重复创建待检项。
     */
    public void submit(Long operatorId, String snapshot, LocalDateTime submittedAt, String description) {
        if (null != this.submittedAt) {
            return;
        }
        this.submittedBy = operatorId;
        this.submittedSnapshot = snapshot;
        this.submittedAt = submittedAt;
        if (null != description) {
            this.description = description;
        }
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
