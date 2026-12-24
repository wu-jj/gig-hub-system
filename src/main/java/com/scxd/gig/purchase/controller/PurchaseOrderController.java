package com.scxd.gig.purchase.controller;

import com.scxd.gig.application.request.Request;
import com.scxd.gig.application.response.Response;
import com.scxd.gig.purchase.command.PurchaseApplyCommand;
import com.scxd.gig.purchase.command.PurchaseApproveCommand;
import com.scxd.gig.purchase.command.PurchaseArriveCommand;
import com.scxd.gig.purchase.command.PurchaseDetailCommand;
import com.scxd.gig.purchase.command.PurchaseProcureCommand;
import com.scxd.gig.purchase.command.PurchaseReceiveCommand;
import com.scxd.gig.purchase.command.query.PurchaseQueryCommand;
import com.scxd.gig.purchase.dto.PurchaseActionResult;
import com.scxd.gig.purchase.dto.PurchaseOrderDTO;
import com.scxd.gig.purchase.dto.PurchaseOrderDetailDTO;
import com.scxd.gig.purchase.dto.PurchasePeopleDTO;
import com.scxd.gig.purchase.service.PurchaseOrderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 采购支线接口。
 * 各动作 URI 与 RBAC 权限 100301-100307 一一对应；写动作统一要求 requestId 幂等与业务版本。
 * 申请佐证与到货凭证通过附件上传绑定当前采购版本，采购状态仍由本控制器动作推进。
 */
@Tag(name = "采购支线", description = "采购申请与重提、任一审批、登记采购、登记到货、确认领用与查询")
@RestController
@RequestMapping("/purchase")
@RequiredArgsConstructor
public class PurchaseOrderController {

    private final PurchaseOrderService purchaseOrderService;

    @Operation(summary = "采购申请与重提", description = "首次申请生成新采购组与版本 1；驳回后重提沿用原采购组并递增版本，旧版本明细与驳回原因保留")
    @PostMapping("/apply")
    public Response<PurchaseActionResult> apply(@Valid @RequestBody PurchaseApplyCommand command) {
        return Response.success(purchaseOrderService.apply(command));
    }

    @Operation(summary = "采购任一审批", description = "同车间主任或维修主管任一人首个有效决定即生效；驳回必须填写原因，且驳回本身不代表维修已恢复")
    @PostMapping("/approve")
    public Response<PurchaseActionResult> approve(@Valid @RequestBody PurchaseApproveCommand command) {
        return Response.success(purchaseOrderService.approve(command));
    }

    @Operation(summary = "登记采购", description = "仅本车间维修主管在已批准后登记，记录采购开始、经办人与说明")
    @PostMapping("/procure")
    public Response<PurchaseActionResult> procure(@Valid @RequestBody PurchaseProcureCommand command) {
        return Response.success(purchaseOrderService.procure(command));
    }

    @Operation(summary = "登记到货", description = "仅本车间维修主管在采购中登记，且该版本必须已上传至少一张到货凭证；登记后通知原维修员领用")
    @PostMapping("/arrive")
    public Response<PurchaseActionResult> arrive(@Valid @RequestBody PurchaseArriveCommand command) {
        return Response.success(purchaseOrderService.arrive(command));
    }

    @Operation(summary = "确认领用", description = "仅原申请维修员本人确认；结束本版本关联的待料区间，无其他未结束待料时恢复维修中")
    @PostMapping("/receive")
    public Response<PurchaseActionResult> receive(@Valid @RequestBody PurchaseReceiveCommand command) {
        return Response.success(purchaseOrderService.receive(command));
    }

    @Operation(summary = "采购列表", description = "先按角色与车间收敛范围再叠加筛选，按申请提交时间倒序；latestOnly 用于统计有效采购时排除旧版本")
    @PostMapping("/query")
    public Response<Page<PurchaseOrderDTO>> query(@Valid @RequestBody Request<PurchaseQueryCommand> request) {
        return Response.success(purchaseOrderService.query(request));
    }

    /** 与采购列表共用查询权限，独立读取人员选项，不给普通分页和侧栏角标增加查询开销。 */
    @Operation(summary = "采购筛选人员", description = "按可查看的全部采购历史提供申请人和审批人选项")
    @PostMapping(value = "/query", params = "options=people")
    public Response<PurchasePeopleDTO> queryPeople() {
        return Response.success(purchaseOrderService.queryPeople());
    }

    @Operation(summary = "采购详情", description = "返回本版本物品明细、同采购组全部版本历史、附件与事件时间线")
    @PostMapping("/detail")
    public Response<PurchaseOrderDetailDTO> detail(@Valid @RequestBody PurchaseDetailCommand command) {
        return Response.success(purchaseOrderService.detail(command));
    }
}
