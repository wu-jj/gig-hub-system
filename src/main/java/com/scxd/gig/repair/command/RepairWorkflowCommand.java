package com.scxd.gig.repair.command;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 维修现场与领导协调命令。
 *
 * @param requestId       客户端本次请求标识，重试时保持不变
 * @param repairNo        原维修单号
 * @param businessVersion 打开详情时的业务版本
 * @param action          现场动作或领导处置动作，不能直接指定目标状态
 * @param reason          员工可不填，领导核实和代记必须说明原因
 * @param targetUserId    改派、增援或结束协作的人员
 * @param scheduleId      指定有效班次，留空由排班服务匹配
 * @param exceptionNo     跨车间审批或处理协作异常时指定的异常编号
 */
@Schema(description = "维修现场和协调办理")
public record RepairWorkflowCommand(
        @NotBlank(message = "请求标识不能为空")
        @Size(max = 64, message = "请求标识不能超过 64 个字符")
        String requestId,
        @NotBlank(message = "维修单号不能为空")
        @Size(max = 32, message = "维修单号不能超过 32 个字符")
        String repairNo,
        @NotNull(message = "业务版本不能为空")
        Integer businessVersion,
        @NotBlank(message = "请选择办理动作")
        @Size(max = 24, message = "办理动作无效")
        String action,
        @Size(max = 1000, message = "说明不能超过 1000 个字符")
        String reason,
        Long targetUserId,
        Long scheduleId,
        @Size(max = 32, message = "异常编号不能超过 32 个字符")
        String exceptionNo
) {
}
