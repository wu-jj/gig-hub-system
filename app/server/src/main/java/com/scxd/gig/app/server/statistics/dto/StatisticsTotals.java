package com.scxd.gig.app.server.statistics.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;

import java.math.BigDecimal;

/**
 * 按去重工单计算数量，维修平均值使用对应的有效样本分别计算。
 *
 * @param responseSamples 首轮接单和到岗有效的单数，包含在办单
 * @param repairSamples 已完有效轮次累计满一分钟的单数，成功单要求全部轮次起止有效
 * @param cycleSamples 成功且报修与确认时间有效的单数
 * @param onTimeBase 有期望时间且确认时间有效的成功单数
 * @param onTime 在期望时间内确认成功的单数
 * @param firstFix 首轮直接确认成功、无返工或纠错的单数
 * @param waitSamples 已结束有效待料区间按单合并后满一分钟的单数
 * @param abnormalOrders 有计时异常的有效单数，同单多项问题只计一次
 * @param missingOrders 异常单中缺少响应、工时或周期必要时间的成功单数
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record StatisticsTotals(long total, long completed, long active, long reworkOrders, long reworkCount,
                               long feedbackOrders, long feedbackCount, long preDispatchVoided, long preparing,
                               long voided, BigDecimal responseAvg, long responseSamples, BigDecimal repairAvg,
                               long repairSamples, BigDecimal cycleAvg, long cycleSamples,
                               long abnormalOrders, long missingOrders, long onTimeBase, long onTime,
                               long firstFix, BigDecimal waitAvg, long waitSamples) {
    /** 全部作废单统一下钻，保留原先按派单前后分列的字段。 */
    @JsonProperty("all_voided")
    public long allVoided() {
        return preDispatchVoided + voided;
    }
}
