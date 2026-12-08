package com.scxd.gig.audit.controller;

import com.scxd.gig.application.request.Request;
import com.scxd.gig.application.response.Response;
import com.scxd.gig.audit.command.query.AuditQueryCommand;
import com.scxd.gig.audit.dto.AuditDTO;
import com.scxd.gig.audit.service.AuditService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "审计流水", description = "业务事件追溯，append-only，任何角色不可删改")
@RestController
@RequestMapping("/audit")
@RequiredArgsConstructor
public class AuditController {

    private final AuditService auditService;

    @Operation(summary = "查询业务事件流水", description = "按业务域、业务单号、动作、操作人与时间范围检索；仅超级管理员可用")
    @PostMapping("/query")
    public Response<Page<AuditDTO>> query(@Valid @RequestBody Request<AuditQueryCommand> request) {
        return Response.success(auditService.query(request));
    }
}
