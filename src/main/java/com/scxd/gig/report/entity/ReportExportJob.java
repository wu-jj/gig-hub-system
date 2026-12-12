package com.scxd.gig.report.entity;

import com.scxd.gig.report.dto.ReportExportDTO;

import java.util.Set;

/**
 * 仅存于 Redis 的导出任务。归属与授权车间由服务端生成，不能通过进度接口返回给客户端。
 * 保留最初选择的车间，便于区分「仅一个车间」和「全部可见车间」两种授权复核方式。
 */
public record ReportExportJob(ReportExportDTO progress, Long owner, Set<Long> workshopIds,
                              String domain, Long workshopId) {

    /** 任务归属不可改写，仅替换本次生成进度。 */
    public ReportExportJob withProgress(ReportExportDTO next) {
        return new ReportExportJob(next, owner, workshopIds, domain, workshopId);
    }
}
