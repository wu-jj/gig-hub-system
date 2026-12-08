package com.scxd.gig.notification.dto;

import com.scxd.gig.notification.entity.BizMessage;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

/**
 * 站内消息响应。
 * 打开消息时仍需按当前权限重新读取业务详情，消息本身不构成数据授权。
 */
@Schema(description = "站内消息")
public record MessageDTO(
        @Schema(description = "消息编号 MSG-NNNNNN")
        String messageNo,
        @Schema(description = "来源事件流水")
        String eventNo,
        @Schema(description = "消息类型")
        String type,
        @Schema(description = "标题")
        String title,
        @Schema(description = "摘要")
        String summary,
        @Schema(description = "跳转业务域")
        String bizType,
        @Schema(description = "跳转业务单号")
        String bizNo,
        @Schema(description = "跳转轮次")
        Integer roundNo,
        @Schema(description = "跳转采购版本")
        Integer version,
        @Schema(description = "生成时间")
        LocalDateTime createdAt,
        @Schema(description = "已读时间，已读不等于业务办结")
        LocalDateTime readAt,
        @Schema(description = "推送受理状态")
        String pushStatus,
        @Schema(description = "推送尝试次数")
        Integer pushAttempts,
        @Schema(description = "推送失败原因")
        String pushError
) {

    public static MessageDTO of(BizMessage message) {
        return new MessageDTO(
                message.getMessageNo(),
                message.getEventNo(),
                message.getType() == null ? null : message.getType().name(),
                message.getTitle(),
                message.getSummary(),
                message.getBizType() == null ? null : message.getBizType().name(),
                message.getBizNo(),
                message.getRoundNo(),
                message.getVersion(),
                message.getCreatedAt(),
                message.getReadAt(),
                message.getPushStatus() == null ? null : message.getPushStatus().name(),
                message.getPushAttempts(),
                message.getPushError()
        );
    }
}
