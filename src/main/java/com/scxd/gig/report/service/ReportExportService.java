package com.scxd.gig.report.service;

import com.scxd.gig.audit.command.AuditCommand;
import com.scxd.gig.audit.enums.AuditBusinessType;
import com.scxd.gig.audit.service.AuditService;
import com.scxd.gig.exception.ForbiddenException;
import com.scxd.gig.exception.ServiceException;
import com.scxd.gig.report.command.ReportQuery;
import com.scxd.gig.report.dto.ReportExportDTO;
import com.scxd.gig.report.dto.ReportResult;
import com.scxd.gig.report.entity.ReportExportJob;
import com.scxd.gig.report.repository.ReportExportRepository;
import com.scxd.gig.report.service.ReportAccessService.Scope;
import com.scxd.gig.util.JsonUtil;
import com.scxd.gig.util.TimeUtil;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.concurrent.DelegatingSecurityContextRunnable;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * 报表导出服务。提交、生成、轮询、下载分别复核实时权限。
 * 只在提交时派发一次生成任务，后续查询和下载不会重跑统计。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReportExportService {
    private static final int FILE_LIMIT = 16 * 1024 * 1024;
    private static final int LIFETIME_MINUTES = 15;
    private final ReportAccessService access;
    private final ReportQueryService queries;
    private final ReportWorkbook workbook;
    private final ReportExportRepository jobs;
    private final AuditService audit;

    // 大报表占用内存与临时磁盘，限制工作线程和队列，不让下载请求挤占业务请求线程。
    private final ThreadPoolExecutor workers = new ThreadPoolExecutor(2, 2, 1, TimeUnit.MINUTES,
            new ArrayBlockingQueue<>(12), task -> new Thread(task, "report-export"));

    /** 将授权快照与导出条件分开保存，后台线程仅承接已有的认证身份。 */
    public ReportExportDTO create(ReportQuery query) {
        query.checkRange();
        Scope scope = access.resolve(query.domain(), query.workshopId(), true);
        String id = UUID.randomUUID().toString().replace("-", "");
        LocalDateTime now = TimeUtil.now();
        var pending = new ReportExportDTO(id, "PENDING", now, null, now.plusMinutes(LIFETIME_MINUTES), null, null);
        var job = new ReportExportJob(pending, scope.owner(), scope.ids(), query.domain(), query.workshopId());
        audit.record(event(job, "REPORT_EXPORT", "标准明细及统计摘要，车间范围 " + scope.ids()
                + "，筛选 " + JsonUtil.writeAsString(query)));
        jobs.save(job);
        try {
            workers.execute(new DelegatingSecurityContextRunnable(() -> generate(job, query, scope)));
            return pending;
        } catch (RejectedExecutionException ex) {
            return failed(job, "导出任务较多，请稍后重试");
        }
    }

    /** 从同一份统计结果生成文件并登记实际主单数，子表行数不计入主单。 */
    private void generate(ReportExportJob job, ReportQuery query, Scope scope) {
        try {
            ReportResult result = queries.export(query, scope);
            byte[] file = workbook.write(query, result, scope.label());
            if (file.length > FILE_LIMIT) {
                failed(job, "报表超过 16 MB，请缩小日期或车间范围后重试");
                return;
            }
            jobs.saveFile(job, file);
            ReportExportDTO ready = job.progress().ready(TimeUtil.now(), result.report().total());
            audit.recordSystem(event(job, "REPORT_EXPORT_READY",
                    "统计快照 " + result.report().asOf() + "，主单 " + ready.count() + " 条"));
            jobs.save(job.withProgress(ready));
        } catch (RuntimeException ex) {
            log.warn("生成报表失败，任务编号 {}，异常类型 {}", job.progress().id(), ex.getClass().getSimpleName());
            failed(job, ex instanceof ForbiddenException ? "报表权限已变化，请重新查询"
                    : ex instanceof ServiceException ? ex.getMessage() : "生成失败，请稍后重试");
        }
    }

    private ReportExportDTO failed(ReportExportJob job, String reason) {
        ReportExportDTO failed = job.progress().failed(reason);
        audit.recordSystem(event(job, "REPORT_EXPORT_FAILED", reason));
        if (TimeUtil.now().isBefore(failed.expiresAt())) jobs.save(job.withProgress(failed));
        return failed;
    }

    public ReportExportDTO status(String id) {
        return authorized(id).progress();
    }

    /** 文件不提供直链，任何一次下载都必须重新核验创建人及原车间范围。 */
    public byte[] download(String id) {
        ReportExportJob job = authorized(id);
        if (!"READY".equals(job.progress().status())) throw new ServiceException("报表尚未生成，请查看导出进度");
        byte[] file = jobs.file(id).orElseThrow(this::expired);
        audit.record(event(job, "REPORT_DOWNLOAD", "下载主单 " + job.progress().count() + " 条"));
        return file;
    }

    private ReportExportJob authorized(String id) {
        if (id == null || !id.matches("[0-9a-f]{32}")) throw expired();
        ReportExportJob job = jobs.find(id).orElseThrow(this::expired);
        if (!TimeUtil.now().isBefore(job.progress().expiresAt())) throw expired();
        Scope scope = access.resolve(job.domain(), job.workshopId(), true);
        if (!scope.owner().equals(job.owner()) || !scope.ids().equals(job.workshopIds())) {
            throw new ForbiddenException("无权读取该导出任务，请重新导出");
        }
        return job;
    }

    private ServiceException expired() {
        return new ServiceException("报表不存在或已过期，请重新导出");
    }

    /** 生成结果由后台任务登记，使用同一业务单号关联原始申请人与筛选条件。 */
    private AuditCommand event(ReportExportJob job, String action, String detail) {
        return AuditCommand.builder().businessType(AuditBusinessType.ACCOUNT).businessNo(job.progress().id())
                .action(action).detail(detail.length() > 2000 ? detail.substring(0, 2000) : detail).build();
    }

    @PreDestroy
    void shutdown() {
        workers.shutdown();
    }
}
