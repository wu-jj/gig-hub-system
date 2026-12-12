package com.scxd.gig.app.server.statistics.dto;

import java.time.LocalDateTime;

/** 指标样本工单，点击后由业务详情接口重新检查权限。 */
public record StatisticsOrder(String orderNo, String status, String machineName, LocalDateTime attribution) {
}
