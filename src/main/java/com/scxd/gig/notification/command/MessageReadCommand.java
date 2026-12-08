package com.scxd.gig.notification.command;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotEmpty;

import java.util.List;

/**
 * 消息已读回执命令。
 * 重复回执不改变首次已读时间，也不会重复扣减未读数。
 *
 * @param messageNos 消息编号集合
 */
@Schema(description = "消息已读回执")
public record MessageReadCommand(
        @Schema(description = "消息编号集合")
        @NotEmpty(message = "消息编号不能为空")
        List<String> messageNos
) {
}
