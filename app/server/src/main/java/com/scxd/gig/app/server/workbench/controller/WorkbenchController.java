package com.scxd.gig.app.server.workbench.controller;

import com.scxd.gig.app.server.workbench.dto.WorkbenchGroupsDTO;
import com.scxd.gig.app.server.workbench.dto.WorkbenchOrdersDTO;
import com.scxd.gig.app.server.workbench.service.WorkbenchService;
import com.scxd.gig.app.server.workbench.repository.WorkbenchOrderRepository.Dimensions;
import org.springframework.web.bind.annotation.ModelAttribute;
import com.scxd.gig.app.server.workbench.service.WorkbenchService.Type;
import com.scxd.gig.application.response.Response;
import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

/** 车间主任的 App 工作台接口。 */
@RestController
@RequestMapping("/app/workbench/orders")
@RequiredArgsConstructor
public class WorkbenchController {

    private final WorkbenchService service;

    @GetMapping("/groups")
    @Operation(summary = "查询本车间工单日期分组与待处理摘要")
    public Response<WorkbenchGroupsDTO> groups(
            @RequestParam(defaultValue = "ALL") Type type,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @ModelAttribute Dimensions dimensions) {
        return Response.success(service.groups(type, status, from, to, dimensions));
    }

    @GetMapping
    @Operation(summary = "按日期分页查询本车间工单")
    public Response<WorkbenchOrdersDTO> orders(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(defaultValue = "ALL") Type type,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "30") int size,
            @ModelAttribute Dimensions dimensions) {
        return Response.success(service.orders(type, status, date, cursor, size, dimensions));
    }
}
