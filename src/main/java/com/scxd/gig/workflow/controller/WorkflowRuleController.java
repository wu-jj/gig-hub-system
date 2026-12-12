package com.scxd.gig.workflow.controller;

import com.scxd.gig.application.response.Response;
import com.scxd.gig.workflow.command.SaveWorkflowRuleCommand;
import com.scxd.gig.workflow.dto.WorkflowRuleDTO;
import com.scxd.gig.workflow.service.WorkflowRuleService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/** 领导管理中的流程规则。统一返回当前版本，保存时须带回读取的版本号。 */
@Tag(name = "维修流程-车间规则")
@RestController
@RequestMapping("/workflow/rules")
@RequiredArgsConstructor
public class WorkflowRuleController {

    private final WorkflowRuleService rules;

    @Operation(summary = "查询指定车间生效的计时规则")
    @GetMapping
    public Response<WorkflowRuleDTO> get(@RequestParam Long workshopId) {
        return Response.success(rules.get(workshopId));
    }

    @Operation(summary = "保存车间规则，仅对新计时生效")
    @PostMapping
    public Response<WorkflowRuleDTO> save(@Valid @RequestBody SaveWorkflowRuleCommand command) {
        return Response.success(rules.save(command));
    }
}
