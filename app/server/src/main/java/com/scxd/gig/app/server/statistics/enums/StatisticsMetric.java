package com.scxd.gig.app.server.statistics.enums;

/** 摘要下钻维度，谓词仅使用后端定义的固定枚举。 */
public enum StatisticsMetric {
    TOTAL("valid"), COMPLETED("valid AND finished"), ACTIVE("valid AND NOT finished"),
    REWORK("valid AND reworks > 0"), FEEDBACK("valid AND feedbacks > 0"),
    PREPARING("preparing"), VOIDED("voided AND dispatched"), PRE_DISPATCH_VOIDED("voided AND NOT dispatched"),
    RESPONSE("valid AND response_minutes IS NOT NULL"),
    REPAIR_TIME("valid AND finished AND repair_minutes IS NOT NULL"),
    CYCLE("valid AND finished AND cycle_minutes IS NOT NULL");

    private final String condition;

    StatisticsMetric(String condition) {
        this.condition = condition;
    }
    public String condition() {
        return condition;
    }
}

