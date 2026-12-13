package com.scxd.gig.app.server.statistics.dto;

/**
 * 维修摘要对应的单据样本。时间单位为整分钟，未采集、倒置和未完成的指标不补零。
 * anomaly 列出时间倒置的项目，missing 列出成功单中无法核对的必要时间，其他异常见 observations。
 */
public record StatisticsTiming(Long responseMinutes, Long repairMinutes, Long cycleMinutes, Long downtimeMinutes,
                               String anomaly, String missing, String observations, Long waitMinutes) {
}
