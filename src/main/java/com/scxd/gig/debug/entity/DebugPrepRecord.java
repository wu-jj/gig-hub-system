package com.scxd.gig.debug.entity;

import com.scxd.gig.debug.enums.PreparationStatus;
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
 * 准备确认记录。
 * append-only：每次确认追加一条，历史确认全部保留，
 * 处理现场反馈时通过 relatedFeedbackNo 关联原反馈。
 */
@Getter
@Entity
@Table(name = "debug_prep_record")
public class DebugPrepRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 32)
    private String orderNo;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private PreparationStatus result;

    /**
     * 准备项目，多选逗号分隔：机台清扫、机台可作业、刀具、夹具、其他物品。
     */
    @Column(length = 500)
    private String items;

    @Column(length = 1000)
    private String description;

    @Column(length = 32)
    private String relatedFeedbackNo;

    @Column(nullable = false)
    private Long confirmedBy;

    @Column(length = 200)
    private String confirmedSnapshot;

    @Column(nullable = false)
    private LocalDateTime confirmedAt;

    @Column(length = 32)
    private String operationNo;

    protected DebugPrepRecord() {
    }

    public static DebugPrepRecord of(String orderNo,
                                     PreparationStatus result,
                                     String items,
                                     String description,
                                     String relatedFeedbackNo,
                                     Long confirmedBy,
                                     String confirmedSnapshot,
                                     LocalDateTime confirmedAt,
                                     String operationNo) {
        DebugPrepRecord record = new DebugPrepRecord();
        record.orderNo = orderNo;
        record.result = result;
        record.items = items;
        record.description = description;
        record.relatedFeedbackNo = relatedFeedbackNo;
        record.confirmedBy = confirmedBy;
        record.confirmedSnapshot = confirmedSnapshot;
        record.confirmedAt = confirmedAt;
        record.operationNo = operationNo;
        return record;
    }
}
