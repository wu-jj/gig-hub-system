package com.scxd.gig.repair.command;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 报修派工命令。
 * 主任在 Web 或 App 发布报修即产生待接单维修单；设备关联本车间机台，检具填写名称、编号与所在工位。
 *
 * @param scheduleId       可选派工班次
 * @param relatedRepairNo  复发时关联原单号
 * @param requestId        请求标识，重复提交不产生重复维修单
 * @param objectType       维修对象类型 EQUIPMENT/FIXTURE
 * @param machineId        机台标识，设备必填
 * @param fixtureAssetId   检具标识，检具必填
 * @param objectName       对象名称，检具可覆盖台账名称
 * @param objectCode       对象编号，检具可覆盖台账编号
 * @param station          检具所在工位
 * @param faultDescription 故障说明
 * @param faultType        故障分类编码
 * @param urgency          紧急程度 NORMAL/URGENT
 * @param expectedAt       期望修复时间，ISO-8601
 * @param remark           备注
 * @param assignType       派工方式 DESIGNATED/RANDOM
 * @param assigneeId       指定被派维修员，随机派工可空
 */
@Schema(description = "报修派工")
public record RepairOrderCreateCommand(
        @Schema(description = "请求标识")
        @NotBlank(message = "请求标识不能为空")
        @Size(max = 64, message = "请求标识长度不能超过 64")
        String requestId,

        @Schema(description = "维修对象类型：EQUIPMENT/FIXTURE")
        @NotBlank(message = "维修对象类型不能为空")
        String objectType,

        @Schema(description = "机台标识，设备必填")
        Long machineId,

        @Schema(description = "检具标识，检具必填")
        Long fixtureAssetId,

        @Schema(description = "对象名称")
        @Size(max = 100, message = "对象名称长度不能超过 100")
        String objectName,

        @Schema(description = "对象编号")
        @Size(max = 100, message = "对象编号长度不能超过 100")
        String objectCode,

        @Schema(description = "检具所在工位")
        @Size(max = 100, message = "工位长度不能超过 100")
        String station,

        @Schema(description = "故障说明")
        @NotBlank(message = "故障说明不能为空")
        @Size(max = 1000, message = "故障说明长度不能超过 1000")
        String faultDescription,

        @Schema(description = "故障分类编码")
        @Size(max = 32, message = "故障分类编码长度不能超过 32")
        String faultType,

        @Schema(description = "紧急程度：NORMAL/URGENT")
        String urgency,

        @Schema(description = "期望修复时间，ISO-8601")
        String expectedAt,

        @Schema(description = "备注")
        @Size(max = 1000, message = "备注长度不能超过 1000")
        String remark,

        @Schema(description = "派工方式：DESIGNATED/RANDOM")
        @NotBlank(message = "派工方式不能为空")
        String assignType,

        @Schema(description = "指定被派维修员标识")
        Long assigneeId,

        @Schema(description = "指定班次，留空取当前或下一有效班次")
        Long scheduleId,

        @Schema(description = "再次发生故障时关联的已结维修单")
        @Size(max = 32, message = "关联单号不能超过 32 个字符")
        String relatedRepairNo
) {
}
