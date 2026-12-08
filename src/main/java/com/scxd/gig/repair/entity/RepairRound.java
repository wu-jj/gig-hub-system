package com.scxd.gig.repair.entity;

import com.scxd.gig.repair.enums.RepairConfirmResult;
import com.scxd.gig.repair.enums.RepairRoundReasonType;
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
 * 维修轮次与主任确认结论。
 * 轮次一经产生不删除、不覆盖：到岗、完工、请求确认与主任结论分别追加信息，
 * 同轮只产生一次有效结论，旧轮记录全部保留。
 */
@Getter
@Entity
@Table(name = "repair_round")
public class RepairRound {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 32)
    private String repairNo;

    @Column(nullable = false)
    private Integer roundNo;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private RepairRoundReasonType reasonType;

    /**
     * 本轮首次有效到岗照时间；追加照片不修改首次时间。
     */
    private LocalDateTime startedAt;

    /**
     * 本轮首次有效完工照时间；追加照片不修改首次时间。
     */
    private LocalDateTime finishedAt;

    /**
     * 维修员请求主任到场时间，不等于完工时间。
     */
    private LocalDateTime confirmRequestedAt;

    @Enumerated(EnumType.STRING)
    @Column(length = 16)
    private RepairConfirmResult confirmResult;

    @Column(length = 1000)
    private String confirmReason;

    private Long confirmBy;

    @Column(length = 200)
    private String confirmSnapshot;

    private LocalDateTime confirmAt;

    @Column(length = 1000)
    private String correctionReason;

    private Integer relatedRoundNo;

    @Column(length = 32)
    private String operationNo;

    protected RepairRound() {
    }

    public static RepairRound of(String repairNo,
                                 Integer roundNo,
                                 RepairRoundReasonType reasonType,
                                 String correctionReason,
                                 Integer relatedRoundNo,
                                 String operationNo) {
        RepairRound round = new RepairRound();
        round.repairNo = repairNo;
        round.roundNo = roundNo;
        round.reasonType = reasonType;
        round.correctionReason = correctionReason;
        round.relatedRoundNo = relatedRoundNo;
        round.operationNo = operationNo;
        return round;
    }

    /**
     * 记录本轮首次有效到岗时间。已到岗的轮次不重复设置开始时间。
     */
    public void markArrived(LocalDateTime arrivedAt) {
        if (null != this.startedAt) {
            return;
        }
        this.startedAt = arrivedAt;
    }

    /**
     * 记录本轮首次有效完工时间。已完工的轮次不重复设置完工时间。
     */
    public void markFinished(LocalDateTime finishedAt) {
        if (null != this.finishedAt) {
            return;
        }
        this.finishedAt = finishedAt;
    }

    /**
     * 记录请求主任到场。已发出请求的轮次不重复记录请求时间。
     */
    public void requestConfirm(LocalDateTime requestedAt) {
        if (null != this.confirmRequestedAt) {
            return;
        }
        this.confirmRequestedAt = requestedAt;
    }

    /**
     * 固化主任结论。结论提交后不再变更，重复请求返回原结论。
     */
    public void confirm(RepairConfirmResult result,
                        Long operatorId,
                        String snapshot,
                        LocalDateTime confirmedAt,
                        String reason) {
        if (null != this.confirmResult) {
            return;
        }
        this.confirmResult = result;
        this.confirmBy = operatorId;
        this.confirmSnapshot = snapshot;
        this.confirmAt = confirmedAt;
        this.confirmReason = reason;
    }

    public boolean isArrived() {
        return null != this.startedAt;
    }

    public boolean isFinished() {
        return null != this.finishedAt;
    }

    public boolean isConfirmRequested() {
        return null != this.confirmRequestedAt;
    }

    public boolean isConfirmed() {
        return null != this.confirmResult;
    }
}
