package com.scxd.gig.report.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

/** 下载进度。只暴露任务标识，不返回对象存储地址或服务器路径。 */
@Schema(description = "统计报表导出进度")
public record ReportExportDTO(
        @Schema(description = "任务编号") String id,
        @Schema(description = "生成中 PENDING、可下载 READY 或失败 FAILED") String status,
        @Schema(description = "请求导出时间") LocalDateTime createdAt,
        @Schema(description = "文件生成时间") LocalDateTime generatedAt,
        @Schema(description = "文件及任务到期时间") LocalDateTime expiresAt,
        @Schema(description = "与下钻一致的主表记录数") Long count,
        @Schema(description = "可供当前用户处理的失败原因") String error
) {
    public ReportExportDTO ready(LocalDateTime now, long rows) {
        return new ReportExportDTO(id, "READY", createdAt, now, expiresAt, rows, null);
    }

    public ReportExportDTO failed(String reason) {
        return new ReportExportDTO(id, "FAILED", createdAt, null, expiresAt, null, reason);
    }
}
