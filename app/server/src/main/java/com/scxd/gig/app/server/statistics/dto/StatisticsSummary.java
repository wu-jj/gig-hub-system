package com.scxd.gig.app.server.statistics.dto;

import java.time.LocalDate;
import java.util.List;

/** 已授权范围、业务日期区间、摘要和当前下钻页。 */
public record StatisticsSummary(String scope, LocalDate from, LocalDate before, StatisticsTotals totals,
                                List<StatisticsOrder> orders, boolean hasMore, List<StatisticsPersonnel> personnel) {
}
