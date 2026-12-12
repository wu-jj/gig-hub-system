package com.scxd.gig.workflow.controller;

import com.scxd.gig.application.response.Response;
import com.scxd.gig.workflow.dto.WorkflowMonitorDTO;
import com.scxd.gig.workflow.service.WorkflowMonitorService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 领导监控只读入口。 */
@Tag(name = "维修流程-领导监控")
@RestController
@RequiredArgsConstructor
public class WorkflowMonitorController {
    private final WorkflowMonitorService monitor;

    @Operation(summary = "查询车间人员排班、在办任务与未结维修异常")
    @GetMapping("/workflow/monitor")
    public Response<WorkflowMonitorDTO> monitor(@RequestParam Long workshopId) {
        return Response.success(monitor.snapshot(workshopId));
    }
}
