package com.scxd.gig.repair.entity;

import com.scxd.gig.exception.ServiceException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;

import java.time.LocalDateTime;

/**
 * 待料区间。
 *
 * <p>提交缺料申请即开始等待；物料领用或说明原因恢复后结束。
 * 同一维修单的多段等待在统计时取并集，重叠只算一次；
 * 待料时长单独列示，不从维修工时中扣减。</p>
 */
@Getter
@Entity
@Table(name = "repair_wait_record")
public class RepairWaitRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 32)
    private String repairNo;

    @Column(nullable = false)
    private Integer roundNo;

    /**
     * 关联采购版本单号，可空；同一维修单可存在多个采购组。
     */
    @Column(length = 32)
    private String purchaseNo;

    @Column(nullable = false)
    private LocalDateTime startedAt;

    private LocalDateTime endedAt;

    /**
     * 例外恢复原因：仍有未领物料时说明为何可以继续维修。
     */
    @Column(length = 1000)
    private String resumeReason;

    private Long startedBy;

    private Long endedBy;

    @Column(length = 32)
    private String operationNo;

    protected RepairWaitRecord() {
    }

    public static RepairWaitRecord of(String repairNo,
                                      Integer roundNo,
                                      String purchaseNo,
                                      LocalDateTime startedAt,
                                      Long startedBy,
                                      String operationNo) {
        RepairWaitRecord record = new RepairWaitRecord();
        record.repairNo = repairNo;
        record.roundNo = roundNo;
        record.purchaseNo = purchaseNo;
        record.startedAt = startedAt;
        record.startedBy = startedBy;
        record.operationNo = operationNo;
        return record;
    }

    /**
     * 结束等待。同一等待事件只关闭一次，结束时间不得早于开始时间。
     */
    public void end(LocalDateTime endedAt, Long endedBy, String resumeReason) {
        if (null != this.endedAt) {
            return;
        }
        if (endedAt.isBefore(this.startedAt)) {
            throw new ServiceException("待料结束时间不得早于开始时间");
        }
        this.endedAt = endedAt;
        this.endedBy = endedBy;
        this.resumeReason = resumeReason;
    }

    public boolean isOpen() {
        return null == this.endedAt;
    }
}
