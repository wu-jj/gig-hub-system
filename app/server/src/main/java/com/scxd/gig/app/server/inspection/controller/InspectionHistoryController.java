package com.scxd.gig.app.server.inspection.controller;

import com.scxd.gig.app.server.inspection.dto.InspectionHistoryDTO;
import com.scxd.gig.app.server.inspection.service.InspectionHistoryService;
import com.scxd.gig.application.response.Response;
import com.scxd.gig.debug.enums.InspectionResult;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** App 检验历史接口，提供检验员本人已判定轮次的分页查询。 */
@RestController
@RequiredArgsConstructor
public class InspectionHistoryController {

    private final InspectionHistoryService service;

    @GetMapping("/app/inspection/history")
    public Response<Page<InspectionHistoryDTO>> history(
            @RequestParam(required = false) InspectionResult result,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return Response.success(service.query(result, page, size));
    }
}
