package com.scxd.gig.debug.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;

/**
 * 不合格尺寸明细。
 * append-only：每行三字段完整，行序由 seq 保留；提交后不允许修改或删除。
 */
@Getter
@Entity
@Table(name = "debug_defect")
public class DebugDefect {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 32)
    private String orderNo;

    @Column(nullable = false)
    private Integer roundNo;

    @Column(nullable = false)
    private Integer seq;

    @Column(nullable = false, length = 100)
    private String dimensionName;

    @Column(nullable = false, length = 200)
    private String standard;

    @Column(nullable = false, length = 200)
    private String measured;

    protected DebugDefect() {
    }

    public static DebugDefect of(String orderNo,
                                 Integer roundNo,
                                 Integer seq,
                                 String dimensionName,
                                 String standard,
                                 String measured) {
        DebugDefect defect = new DebugDefect();
        defect.orderNo = orderNo;
        defect.roundNo = roundNo;
        defect.seq = seq;
        defect.dimensionName = dimensionName;
        defect.standard = standard;
        defect.measured = measured;
        return defect;
    }
}
