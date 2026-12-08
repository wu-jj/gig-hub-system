package com.scxd.gig.repair.controller;

import com.scxd.gig.application.request.Request;
import com.scxd.gig.application.response.Response;
import com.scxd.gig.repair.command.RepairAcceptCommand;
import com.scxd.gig.repair.command.RepairConfirmCommand;
import com.scxd.gig.repair.command.RepairDetailCommand;
import com.scxd.gig.repair.command.RepairOrderCreateCommand;
import com.scxd.gig.repair.command.RepairRequestConfirmCommand;
import com.scxd.gig.repair.command.RepairResumeCommand;
import com.scxd.gig.repair.command.RepairVoidCommand;
import com.scxd.gig.repair.command.query.RepairQueryCommand;
import com.scxd.gig.repair.dto.RepairActionResult;
import com.scxd.gig.repair.dto.RepairOrderDTO;
import com.scxd.gig.repair.dto.RepairOrderDetailDTO;
import com.scxd.gig.repair.service.RepairOrderService;
import com.scxd.gig.security.authentication.user.dto.UserAccountDTO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 维修线接口。
 * 各动作 URI 与 RBAC 权限 100201-100209 一一对应；写动作统一要求 requestId 幂等与业务版本。
 * 到岗照与完工照通过附件上传触发本轮时间记录，不单独占用业务动作入口。
 */
@Tag(name = "维修线", description = "报修派工、接单、请求确认、主任确认、待料恢复、作废与查询")
@RestController
@RequestMapping("/repair")
@RequiredArgsConstructor
public class RepairOrderController {

    private final RepairOrderService repairOrderService;

    @Operation(summary = "报修派工", description = "设备关联本车间机台，检具填写名称、编号与所在工位；指定与随机使用同一合法候选集")
    @PostMapping("/order/create")
    public Response<RepairActionResult> create(@Valid @RequestBody RepairOrderCreateCommand command) {
        return Response.success(repairOrderService.create(command));
    }

    @Operation(summary = "维修接单", description = "只记录接受时间，到岗时间仍为空；返工轮由原维修员继续，无需重新接单")
    @PostMapping("/order/accept")
    public Response<RepairActionResult> accept(@Valid @RequestBody RepairAcceptCommand command) {
        return Response.success(repairOrderService.accept(command));
    }

    @Operation(summary = "请求主任到场确认", description = "本轮到岗照与完工照齐全、待料已结束后才可发出；发出请求不等于主任确认成功")
    @PostMapping("/order/request-confirm")
    public Response<RepairActionResult> requestConfirm(@Valid @RequestBody RepairRequestConfirmCommand command) {
        return Response.success(repairOrderService.requestConfirm(command));
    }

    @Operation(summary = "主任维修确认", description = "成功结单；返工必须填写原因并追加新轮，同轮只产生一次有效结论")
    @PostMapping("/order/confirm")
    public Response<RepairActionResult> confirm(@Valid @RequestBody RepairConfirmCommand command) {
        return Response.success(repairOrderService.confirm(command));
    }

    @Operation(summary = "维修单作废", description = "仅非终态可作废，原因必填，原记录与采购全部保留；未处置采购的处置规则见 Q-09")
    @PostMapping("/order/void")
    public Response<RepairActionResult> voidOrder(@Valid @RequestBody RepairVoidCommand command) {
        return Response.success(repairOrderService.voidOrder(command));
    }

    @Operation(summary = "待料恢复维修", description = "仍有未领物料时必须说明原因；恢复后追加待料结束事件，维修工时不扣减待料")
    @PostMapping("/order/resume")
    public Response<RepairActionResult> resume(@Valid @RequestBody RepairResumeCommand command) {
        return Response.success(repairOrderService.resume(command));
    }

    @Operation(summary = "维修单列表", description = "先按角色与车间收敛范围再叠加筛选，按报修派工时间倒序")
    @PostMapping("/order/query")
    public Response<Page<RepairOrderDTO>> query(@Valid @RequestBody Request<RepairQueryCommand> request) {
        return Response.success(repairOrderService.query(request));
    }

    @Operation(summary = "维修单详情", description = "返回历轮到岗完工与主任结论、待料区间、附件、事件时间线与单据计时")
    @PostMapping("/order/detail")
    public Response<RepairOrderDetailDTO> detail(@Valid @RequestBody RepairDetailCommand command) {
        return Response.success(repairOrderService.detail(command));
    }

    @Operation(summary = "维修派工候选", description = "只返回本车间启用中的维修员，停用账号不进入候选集")
    @GetMapping("/order/candidates")
    public Response<List<UserAccountDTO>> candidates() {
        return Response.success(repairOrderService.candidates());
    }
}
