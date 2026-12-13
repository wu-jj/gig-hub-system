package com.scxd.gig.workflow.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/** 限定到车间及有效时段的汇报关系；代理到期后自动恢复原汇报链。 */
@Getter
@Setter
@Entity
@Table(name = "org_reporting_line")
public class ReportingLine {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long userId;
    private Long leaderId;
    private Long workshopId;
    private String relationType;
    private LocalDateTime effectiveFrom;
    private LocalDateTime effectiveTo;
    private String status;

    public boolean appliesAt(LocalDateTime time) {
        return "ENABLED".equals(status) && !time.isBefore(effectiveFrom)
                && (effectiveTo == null || time.isBefore(effectiveTo));
    }
}
