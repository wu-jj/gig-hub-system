package com.scxd.gig.workflow.controller;

import com.scxd.gig.application.response.Response;
import com.scxd.gig.workflow.command.BatchShiftCommand;
import com.scxd.gig.workflow.command.CopyWeekCommand;
import com.scxd.gig.workflow.dto.ReportingLineDTO;
import com.scxd.gig.workflow.dto.ShiftDTO;
import com.scxd.gig.workflow.dto.WorkflowPersonDTO;
import com.scxd.gig.workflow.dto.WorkflowWorkshopDTO;
import com.scxd.gig.workflow.service.RosterManagementService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

/** 排班与汇报关系管理。查询、排班维护和汇报关系维护分别授权。 */
@Tag(name = "维修流程-人员与排班")
@RestController
@RequestMapping("/workflow")
@RequiredArgsConstructor
public class RosterController {
    private final RosterManagementService management;

    @Operation(summary = "查询有权排班的车间")
    @GetMapping("/workshops")
    public Response<List<WorkflowWorkshopDTO>> workshops() {
        return Response.success(management.workshops());
    }

    @Operation(summary = "查询车间人员及可选上级")
    @GetMapping("/people")
    public Response<List<WorkflowPersonDTO>> people(@RequestParam Long workshopId) {
        return Response.success(management.people(workshopId));
    }

    @Operation(summary = "按起班日期查询排班，含首尾日期")
    @GetMapping("/shifts")
    public Response<List<ShiftDTO>> shifts(@RequestParam Long workshopId, @RequestParam LocalDate from,
                                           @RequestParam LocalDate to) {
        return Response.success(management.shifts(workshopId, from, to));
    }

    @Operation(summary = "批量新增或修改班次，支持换班、休假与代班")
    @PostMapping("/shifts")
    public Response<List<ShiftDTO>> saveShifts(@Valid @RequestBody BatchShiftCommand command) {
        return Response.success(management.saveShifts(command.items()));
    }

    @Operation(summary = "将上周常规班次复制到指定周")
    @PostMapping("/shifts/copy")
    public Response<List<ShiftDTO>> copy(@Valid @RequestBody CopyWeekCommand command) {
        return Response.success(management.copy(command));
    }

    @Operation(summary = "查询车间汇报关系")
    @GetMapping("/lines")
    public Response<List<ReportingLineDTO>> lines(@RequestParam Long workshopId) {
        return Response.success(management.lines(workshopId));
    }

    @Operation(summary = "管理员新增、调整或停用汇报关系")
    @PostMapping("/lines")
    public Response<ReportingLineDTO> saveLine(@Valid @RequestBody ReportingLineDTO dto) {
        return Response.success(management.saveLine(dto));
    }
}
