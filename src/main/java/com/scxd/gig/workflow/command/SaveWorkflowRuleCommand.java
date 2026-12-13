package com.scxd.gig.workflow.command;

import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.scxd.gig.application.request.ExactLongConverter;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;

/**
 * 整体提交车间计时规则。先检查小数位再转换分钟，避免 JSON 浮点数被静默截断。
 *
 * @param workshopId 所属车间
 * @param beforeShiftMinutes 上班前提前提醒
 * @param receiptReminderMinutes 接单催办
 * @param receiptTimeoutMinutes 未回应上报
 * @param confirmationTimeoutMinutes 首次验收超时
 * @param escalationMinutes 协调、审批及后续上报间隔
 * @param handoverMinutes 下班前交接提醒
 * @param version 打开页面时读取的版本
 */
@Schema(description = "按车间整体保存计时规则，时间单位为分钟")
public record SaveWorkflowRuleCommand(
        @Schema(description = "车间标识")
        @JsonDeserialize(converter = ExactLongConverter.class)
        @NotNull(message = "请选择车间") @Positive(message = "车间标识必须为正整数") Long workshopId,
        @Schema(description = "班前提醒分钟数")
        @NotNull(message = "请填写班前提醒时间")
        @Digits(integer = 3, fraction = 0, message = "班前提醒时间必须为整数")
        @Min(value = 1, message = "班前提醒至少为 1 分钟")
        @Max(value = 180, message = "班前提醒不能超过 180 分钟")
        BigDecimal beforeShiftMinutes,
        @Schema(description = "接单催办分钟数")
        @NotNull(message = "请填写接单催办时间")
        @Digits(integer = 4, fraction = 0, message = "接单催办时间必须为整数")
        @Min(value = 1, message = "接单催办至少为 1 分钟")
        @Max(value = 1440, message = "接单催办不能超过 1440 分钟")
        BigDecimal receiptReminderMinutes,
        @Schema(description = "未回应上报分钟数")
        @NotNull(message = "请填写未回应上报时间")
        @Digits(integer = 4, fraction = 0, message = "未回应上报时间必须为整数")
        @Min(value = 1, message = "未回应上报至少为 1 分钟")
        @Max(value = 1440, message = "未回应上报不能超过 1440 分钟")
        BigDecimal receiptTimeoutMinutes,
        @Schema(description = "首次验收超时分钟数")
        @NotNull(message = "请填写首次验收超时时间")
        @Digits(integer = 4, fraction = 0, message = "首次验收超时时间必须为整数")
        @Min(value = 1, message = "首次验收超时至少为 1 分钟")
        @Max(value = 1440, message = "首次验收超时不能超过 1440 分钟")
        BigDecimal confirmationTimeoutMinutes,
        @Schema(description = "逐级上报间隔分钟数")
        @NotNull(message = "请填写逐级上报间隔时间")
        @Digits(integer = 4, fraction = 0, message = "逐级上报间隔时间必须为整数")
        @Min(value = 1, message = "逐级上报间隔至少为 1 分钟")
        @Max(value = 1440, message = "逐级上报间隔不能超过 1440 分钟")
        BigDecimal escalationMinutes,
        @Schema(description = "班末交接提醒分钟数")
        @NotNull(message = "请填写班末交接提醒时间")
        @Digits(integer = 3, fraction = 0, message = "班末交接提醒时间必须为整数")
        @Min(value = 1, message = "班末交接提醒至少为 1 分钟")
        @Max(value = 180, message = "班末交接提醒不能超过 180 分钟")
        BigDecimal handoverMinutes,
        @Schema(description = "读取时的规则版本")
        @JsonDeserialize(converter = ExactLongConverter.class)
        @NotNull(message = "缺少规则版本") @PositiveOrZero(message = "规则版本不能为负数") Long version
) {
}
