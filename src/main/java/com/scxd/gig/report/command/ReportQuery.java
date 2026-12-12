package com.scxd.gig.report.command;

import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.scxd.gig.application.request.ExactIntegerConverter;
import com.scxd.gig.application.request.ExactLongConverter;
import com.scxd.gig.exception.ServiceException;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/** 双看板、同条件下钻与导出共用的查询命令。范围由服务端取登录人的实际授权后再次收敛。 */
@Schema(description = "统计查询及导出条件")
public record ReportQuery(
        @Schema(description = "调试 DEBUG、维修 REPAIR、采购 PURCHASE")
        @NotNull(message = "请选择报表类型") @Pattern(regexp = "DEBUG|REPAIR|PURCHASE", message = "报表类型无效") String domain,
        @Schema(description = "开始日期，含当日") @NotNull(message = "请选择开始日期") LocalDate startDate,
        @Schema(description = "结束日期，含当日") @NotNull(message = "请选择结束日期") LocalDate endDate,
        @Schema(description = "趋势分组，按日 DAY、周 WEEK 或月 MONTH")
        @NotNull(message = "请选择统计粒度") @Pattern(regexp = "DAY|WEEK|MONTH", message = "统计粒度无效") String period,
        @Schema(description = "车间标识，未选时查询所有授权车间")
        @JsonDeserialize(converter = ExactLongConverter.class) @Positive(message = "车间编号无效") Long workshopId,
        @Schema(description = "产线") @Size(max = 100, message = "产线条件过长") String line,
        @Schema(description = "机台") @Size(max = 100, message = "机台条件过长") String machine,
        @Schema(description = "人员") @Size(max = 100, message = "人员条件过长") String employee,
        @Schema(description = "产品") @Size(max = 100, message = "产品条件过长") String product,
        @Schema(description = "工序") @Size(max = 100, message = "工序条件过长") String process,
        @Schema(description = "故障类型") @Size(max = 100, message = "故障条件过长") String faultType,
        @Schema(description = "维修对象类型") @Pattern(regexp = "EQUIPMENT|FIXTURE", message = "维修对象类型无效") String objectType,
        @Schema(description = "单号或关键词") @Size(max = 100, message = "关键词过长") String keyword,
        @Schema(description = "下钻指标") @Size(max = 100, message = "指标无效") String metric,
        @Schema(description = "下钻维度") @Size(max = 100, message = "维度无效") String dimension,
        @Schema(description = "下钻分组标识") @Size(max = 500, message = "分组条件过长") String groupKey,
        @Schema(description = "明细页码，从一开始，每页三十条") @Min(value = 1, message = "页码无效")
        @JsonDeserialize(converter = ExactIntegerConverter.class)
        @Max(value = 1000000, message = "页码超出范围") Integer page
) {
    public ReportQuery {
        line = clean(line);
        machine = clean(machine);
        employee = clean(employee);
        product = clean(product);
        process = clean(process);
        faultType = clean(faultType);
        objectType = clean(objectType);
        keyword = clean(keyword);
        metric = clean(metric);
        dimension = clean(dimension);
        if (groupKey != null && groupKey.isBlank()) groupKey = null;
        if (page == null) page = 1;
    }

    private static String clean(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    /** 日历含首尾两天，单次允许完整闰年。明细只能选择一个指标或一个分组。 */
    public void checkRange() {
        long days = ChronoUnit.DAYS.between(startDate, endDate);
        if (days < 0 || days >= 366 || startDate.getYear() < 1000 || endDate.getYear() >= 9999) {
            throw new ServiceException("请按起止顺序选择不超过 366 天的统计范围");
        }
        if ((dimension == null) != (groupKey == null) || metric != null && dimension != null) {
            throw new ServiceException("请选择一个指标或一个完整的分组进行下钻");
        }
    }
}
