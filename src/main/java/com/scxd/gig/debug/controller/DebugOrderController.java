package com.scxd.gig.debug.controller;

import com.scxd.gig.application.request.Request;
import com.scxd.gig.application.response.Response;
import com.scxd.gig.debug.command.DebugAcceptCommand;
import com.scxd.gig.debug.command.DebugClaimCommand;
import com.scxd.gig.debug.command.DebugCorrectionCommand;
import com.scxd.gig.debug.command.DebugDetailCommand;
import com.scxd.gig.debug.command.DebugFeedbackCommand;
import com.scxd.gig.debug.command.DebugInspectCommand;
import com.scxd.gig.debug.command.DebugOrderCreateCommand;
import com.scxd.gig.debug.command.DebugPublishCommand;
import com.scxd.gig.debug.command.DebugReissueCommand;
import com.scxd.gig.debug.command.DebugSubmitCommand;
import com.scxd.gig.debug.command.DebugVoidCommand;
import com.scxd.gig.debug.command.query.DebugQueryCommand;
import com.scxd.gig.debug.command.query.InspectionPoolCommand;
import com.scxd.gig.debug.dto.DebugActionResult;
import com.scxd.gig.debug.dto.DebugOrderDTO;
import com.scxd.gig.debug.dto.DebugOrderDetailDTO;
import com.scxd.gig.debug.dto.InspectionPoolDTO;
import com.scxd.gig.debug.service.DebugOrderService;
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
 * 调试线接口。
 * 各动作 URI 与 RBAC 权限 100101-100114 一一对应；写动作统一要求 requestId 幂等与业务版本，
 * 列表与详情在服务端按角色与车间重新收敛范围，不依赖前端传参放行。
 */
@Tag(name = "调试线", description = "调试单准备、派单、接单、现场反馈、原单重派、送检、检验、返工与作废")
@RestController
@RequestMapping("/debug")
@RequiredArgsConstructor
public class DebugOrderController {

    private final DebugOrderService debugOrderService;

    @Operation(summary = "保存待准备", description = "生成新调试单并进入本车间主任准备待办，尚不通知调试员。"
            + "同时提供原单号和业务版本时，从本车间已作废调试单关联重建，每张原单仅限一次")
    @PostMapping("/order/create")
    public Response<DebugActionResult> create(@Valid @RequestBody DebugOrderCreateCommand command) {
        return Response.success(debugOrderService.create(command));
    }

    @Operation(summary = "确认准备完成并派发", description = "追加准备确认与派发批次；首次派发写入首次派单时间，随机派单从本车间合法候选集一次抽取一人")
    @PostMapping("/order/publish")
    public Response<DebugActionResult> publish(@Valid @RequestBody DebugPublishCommand command) {
        return Response.success(debugOrderService.publish(command));
    }

    @Operation(summary = "处理现场反馈并原单重派", description = "保留单号、首次派单时间、旧照片与返工标记，不新增工单、不覆盖历史轮次")
    @PostMapping("/order/reissue")
    public Response<DebugActionResult> reissue(@Valid @RequestBody DebugReissueCommand command) {
        return Response.success(debugOrderService.reissue(command));
    }

    @Operation(summary = "调试接单", description = "本人只能接受当前派发批次；重派后旧批次请求按冲突拒绝")
    @PostMapping("/order/accept")
    public Response<DebugActionResult> accept(@Valid @RequestBody DebugAcceptCommand command) {
        return Response.success(debugOrderService.accept(command));
    }

    @Operation(summary = "现场准备不足反馈", description = "原单回到待准备并停止继续送检，此前凭证全部保留；准备不足不增加检验返工次数")
    @PostMapping("/order/feedback")
    public Response<DebugActionResult> feedback(@Valid @RequestBody DebugFeedbackCommand command) {
        return Response.success(debugOrderService.feedback(command));
    }

    @Operation(summary = "提交送检", description = "校验本批次工位照与本轮产品照齐全后进入待检验，并通知本车间检验员")
    @PostMapping("/order/submit")
    public Response<DebugActionResult> submit(@Valid @RequestBody DebugSubmitCommand command) {
        return Response.success(debugOrderService.submit(command));
    }

    @Operation(summary = "领取待检", description = "仅 App 检验员可领取，首个成功者占有当前轮判定权")
    @PostMapping("/order/claim")
    public Response<DebugActionResult> claim(@Valid @RequestBody DebugClaimCommand command) {
        return Response.success(debugOrderService.claim(command));
    }

    @Operation(summary = "提交检验判定", description = "仅本轮领取人可在 App 判定。合格结单，不合格须提交尺寸明细并新增返工轮")
    @PostMapping("/order/inspect")
    public Response<DebugActionResult> inspect(@Valid @RequestBody DebugInspectCommand command) {
        return Response.success(debugOrderService.inspect(command));
    }

    @Operation(summary = "调试单作废", description = "仅非终态可作废，原因必填，原内容与历轮记录全部保留")
    @PostMapping("/order/void")
    public Response<DebugActionResult> voidOrder(@Valid @RequestBody DebugVoidCommand command) {
        return Response.success(debugOrderService.voidOrder(command));
    }

    @Operation(summary = "追加判错纠错轮", description = "旧结论保留，按纠错类型追加执行轮或检验轮；纠错权责最终范围见需求待确认项 Q-07")
    @PostMapping("/order/correction")
    public Response<DebugActionResult> correction(@Valid @RequestBody DebugCorrectionCommand command) {
        return Response.success(debugOrderService.correction(command));
    }

    @Operation(summary = "调试单列表", description = "先按角色与车间收敛范围再叠加筛选；已派发按首次派单日期排序，未派待准备按创建日期排在末尾")
    @PostMapping("/order/query")
    public Response<Page<DebugOrderDTO>> query(@Valid @RequestBody Request<DebugQueryCommand> request) {
        return Response.success(debugOrderService.query(request));
    }

    @Operation(summary = "调试单详情", description = "打开时按当前权限重新校验，返回准备记录、派发批次、现场反馈、历轮结论、附件与审计流水")
    @PostMapping("/order/detail")
    public Response<DebugOrderDetailDTO> detail(@Valid @RequestBody DebugDetailCommand command) {
        return Response.success(debugOrderService.detail(command));
    }

    @Operation(summary = "调试派单候选", description = "只返回本车间启用中的调试员，停用账号不进入候选集")
    @GetMapping("/order/candidates")
    public Response<List<UserAccountDTO>> candidates() {
        return Response.success(debugOrderService.candidates());
    }

    @Operation(summary = "本车间待检池", description = "主任在 Web 只读本车间待检进度，检验员查看未领取和本人领取的任务")
    @PostMapping("/inspection/pool")
    public Response<Page<InspectionPoolDTO>> inspectionPool(@Valid @RequestBody Request<InspectionPoolCommand> request) {
        return Response.success(debugOrderService.inspectionPool(request));
    }
}
