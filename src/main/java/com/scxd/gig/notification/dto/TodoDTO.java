package com.scxd.gig.notification.dto;

import com.scxd.gig.notification.entity.BizTodo;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

/**
 * 待办响应。
 * 失效待办同样保留，便于追溯任务交接与来源。
 */
@Schema(description = "待办项")
public record TodoDTO(
        @Schema(description = "待办编号 TD-NNNNNN")
        String todoNo,
        @Schema(description = "负责人账号标识")
        Long ownerId,
        @Schema(description = "待办类型")
        String type,
        @Schema(description = "业务域")
        String bizType,
        @Schema(description = "业务单号")
        String bizNo,
        @Schema(description = "待办状态 PENDING/DONE/INVALID")
        String status,
        @Schema(description = "生成时间")
        LocalDateTime createdAt,
        @Schema(description = "关闭时间")
        LocalDateTime closedAt,
        @Schema(description = "主任本人待确认维修单的报修时间，其他待办或无权查看时为空")
        LocalDateTime repairDispatchedAt
) {

    public static TodoDTO of(BizTodo todo) {
        return of(todo, null);
    }

    public static TodoDTO of(BizTodo todo, LocalDateTime repairDispatchedAt) {
        return new TodoDTO(
                todo.getTodoNo(),
                todo.getOwnerId(),
                todo.getType() == null ? null : todo.getType().name(),
                todo.getBizType() == null ? null : todo.getBizType().name(),
                todo.getBizNo(),
                todo.getStatus() == null ? null : todo.getStatus().name(),
                todo.getCreatedAt(),
                todo.getClosedAt(),
                repairDispatchedAt
        );
    }
}
