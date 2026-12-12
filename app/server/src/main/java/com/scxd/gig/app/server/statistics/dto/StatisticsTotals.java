package com.scxd.gig.app.server.statistics.dto;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;

import java.math.BigDecimal;

/** 按去重工单计算数量，维修平均值使用对应的有效样本分别计算。 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record StatisticsTotals(long total, long completed, long active, long reworkOrders, long reworkCount,
                               long feedbackOrders, long feedbackCount, long preDispatchVoided, long preparing,
                               long voided, BigDecimal responseAvg, long responseSamples, BigDecimal repairAvg,
                               long repairSamples, BigDecimal cycleAvg, long cycleSamples) {
}
