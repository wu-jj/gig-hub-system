package com.scxd.gig.app.server.statistics.dto;

import com.scxd.gig.app.server.statistics.enums.StatisticsMetric;
import com.scxd.gig.app.server.statistics.enums.StatisticsPeriod;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;

/** 日月归属日期、指标下钻和可选的组合筛选。 */
public record StatisticsQuery(
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
        StatisticsPeriod period, StatisticsMetric metric, Integer page,
        String machine, Long assigneeId, String product, String process, String faultType) {
}
