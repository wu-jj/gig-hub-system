package com.scxd.gig.app.server.statistics.dto;

import java.time.LocalDateTime;

/**
 * 指标下钻中的唯一工单。归属时间是首次派发、派前创建或报修时间，人员使用对应派工快照。
 * 维修计时仅供核对统计样本，打开完整单据仍由原详情接口重新鉴权。
 */
public record StatisticsOrder(String orderNo, String status, String machineName, LocalDateTime attribution,
                              String assigneeSnapshot, long reworkCount, long feedbackCount, StatisticsTiming timing,
                              String machineCode, String title, String subtitle, boolean dispatched, boolean urgent,
                              boolean preparationIncomplete) {
}
