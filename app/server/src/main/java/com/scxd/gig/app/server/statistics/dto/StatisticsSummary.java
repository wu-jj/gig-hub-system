package com.scxd.gig.app.server.statistics.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 已授权范围、业务日期区间、摘要和当前下钻页。
 *
 * @param before 业务日期区间的排他上界
 * @param queriedAt 本次查询的香港业务时间，进行中记录的时间校验以此为准
 */
public record StatisticsSummary(String scope, LocalDate from, LocalDate before, StatisticsTotals totals,
                                List<StatisticsOrder> orders, boolean hasMore, List<StatisticsPersonnel> personnel,
                                LocalDateTime queriedAt, String workshopName) {
}
