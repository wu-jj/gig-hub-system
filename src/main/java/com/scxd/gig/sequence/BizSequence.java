package com.scxd.gig.sequence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/**
 * 单号序列。全局编号保存已分配的最大数值，日期编号沿用原来的 Redis 故障兜底。
 */
@Getter
@Setter
@Entity
@Table(name = "biz_sequence")
public class BizSequence {

    @Id
    @Column(name = "seq_name")
    private String seqName;

    @Column(name = "current_value")
    private Long currentValue;
}
