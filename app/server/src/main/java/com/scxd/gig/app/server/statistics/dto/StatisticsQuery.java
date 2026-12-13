package com.scxd.gig.app.server.statistics.dto;

import com.scxd.gig.app.server.statistics.enums.StatisticsMetric;
import com.scxd.gig.app.server.statistics.enums.StatisticsPeriod;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;

/**
 * 日月归属日期、指标下钻和可选的组合筛选。车间范围不接受客户端指定。
 *
 * @param assigneeId 调试首派人员或维修主修的账号标识
 * @param lineId 调试单建单时记录的产线标识
 * @param status 查询时主单当前状态，按业务线校验
 */
public record StatisticsQuery(
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
        StatisticsPeriod period, StatisticsMetric metric, Integer page,
        String machine, Long assigneeId, String product, String process, String faultType,
        Long lineId, String status) {
}
