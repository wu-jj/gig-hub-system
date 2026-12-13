package com.scxd.gig.app.server.inspection.dto;

import com.scxd.gig.debug.enums.InspectionResult;

import java.time.LocalDateTime;

/** 检验员本人已判定的调试轮次。 */
public record InspectionHistoryDTO(
        String orderNo,
        Integer roundNo,
        InspectionResult result,
        LocalDateTime inspectedAt,
        String machineCode,
        String productModel,
        String processName
) {
}
