package com.scxd.gig.repair.controller;

import com.scxd.gig.application.response.Response;
import com.scxd.gig.repair.command.RepairWorkflowCommand;
import com.scxd.gig.repair.dto.RepairActionResult;
import com.scxd.gig.repair.service.RepairWorkflowService;
import com.scxd.gig.security.authentication.user.dto.UserAccountDTO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 维修现场与领导协调入口，原有接单、报工与验收接口继续保留。 */
@Tag(name = "维修协调")
@RestController
@RequestMapping("/repair/workflow")
@RequiredArgsConstructor
public class RepairWorkflowController {

    private final RepairWorkflowService workflowService;

    @Operation(summary = "办理维修现场动作、交接、协作审批或领导处置")
    @PostMapping("/action")
    public Response<RepairActionResult> action(@Valid @RequestBody RepairWorkflowCommand command) {
        return Response.success(workflowService.action(command));
    }

    @Operation(summary = "查询可改派人员，增援时可包含同厂其他车间")
    @GetMapping("/candidates")
    public Response<List<UserAccountDTO>> candidates(@RequestParam String repairNo,
                                                      @RequestParam(defaultValue = "false") boolean crossWorkshop) {
        return Response.success(workflowService.candidates(repairNo, crossWorkshop));
    }
}
