package com.scxd.gig.workflow.dto;

import com.scxd.gig.workflow.entity.ReportingLine;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDateTime;

/** 汇报关系，生效起点包含、终点不包含。 */
public record ReportingLineDTO(Long id, @NotNull Long userId, @NotNull Long leaderId, @NotNull Long workshopId,
                               @NotBlank String relationType, @NotNull LocalDateTime effectiveFrom,
                               LocalDateTime effectiveTo, @NotBlank String status) {
    public static ReportingLineDTO of(ReportingLine line) {
        return new ReportingLineDTO(line.getId(), line.getUserId(), line.getLeaderId(), line.getWorkshopId(),
                line.getRelationType(), line.getEffectiveFrom(), line.getEffectiveTo(), line.getStatus());
    }
}
