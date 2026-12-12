package com.scxd.gig.app.server.statistics.dto;

/** 按首次被派调试员或维修主修汇总同一业务周期内的有效工单。 */
public record StatisticsPersonnel(long assigneeId, String assigneeSnapshot,
                                  long total, long completed, long active, long reworkOrders, long preparing) {
}
