package com.scxd.gig.app.server.statistics.enums;

/** 摘要下钻维度，谓词仅使用后端定义的固定枚举。 */
public enum StatisticsMetric {
    TOTAL("valid"), COMPLETED("valid AND finished"), ACTIVE("valid AND NOT finished"),
    REWORK("valid AND reworks > 0"), FEEDBACK("valid AND feedbacks > 0"),
    PREPARING("preparing"), VOIDED("voided AND dispatched"), PRE_DISPATCH_VOIDED("voided AND NOT dispatched"),
    /** 原型的作废卡包含派前作废，旧接口保留分列。按时只对有有效确认时间的期望单判断。 */
    ALL_VOIDED("voided"), ON_TIME("valid AND finished AND cycle_minutes IS NOT NULL AND on_time"),
    WAIT("valid AND wait_minutes IS NOT NULL"),
    RESPONSE("valid AND response_minutes IS NOT NULL"),
    REPAIR_TIME("valid AND finished AND repair_minutes IS NOT NULL"),
    CYCLE("valid AND finished AND cycle_minutes IS NOT NULL"),
    /** 同一有效维修单可有多项异常，按单号只计一次。 */
    ABNORMAL("valid AND (anomaly IS NOT NULL OR missing IS NOT NULL OR observations IS NOT NULL)"),
    /** 缺失必要起止的成功单与仍在办理的单据分开核对。 */
    MISSING("valid AND finished AND missing IS NOT NULL");

    private final String condition;

    StatisticsMetric(String condition) {
        this.condition = condition;
    }
    public String condition() {
        return condition;
    }
}

