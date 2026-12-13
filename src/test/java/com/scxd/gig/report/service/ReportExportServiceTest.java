package com.scxd.gig.report.service;

import com.scxd.gig.audit.service.AuditService;
import com.scxd.gig.exception.ForbiddenException;
import com.scxd.gig.exception.ServiceException;
import com.scxd.gig.report.command.ReportQuery;
import com.scxd.gig.report.dto.ReportDTO;
import com.scxd.gig.report.dto.ReportExportDTO;
import com.scxd.gig.report.dto.ReportResult;
import com.scxd.gig.report.entity.ReportExportJob;
import com.scxd.gig.report.repository.ReportExportRepository;
import com.scxd.gig.report.service.ReportAccessService.Scope;
import com.scxd.gig.util.JsonUtil;
import com.scxd.gig.util.TimeUtil;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 复核同车间不同账号、换岗、撤权、超时和重复下载，避免仅凭任务编号读取报表。 */
class ReportExportServiceTest {
    private static final String ID = "a".repeat(32);
    private final ReportAccessService access = mock(ReportAccessService.class);
    private final ReportQueryService queries = mock(ReportQueryService.class);
    private final ReportWorkbook workbook = mock(ReportWorkbook.class);
    private final ReportExportRepository jobs = mock(ReportExportRepository.class);
    private final AuditService audit = mock(AuditService.class);
    private final ReportExportService service = new ReportExportService(access, queries, workbook, jobs, audit);
    private final Scope owner = new Scope(2L, Set.of(5L), "一车间");
    private final LocalDateTime now = TimeUtil.now();

    @AfterEach
    void closeWorkers() {
        service.shutdown();
    }

    @Test
    @DisplayName("导出全部下钻结果一次，轮询及重复下载都不重跑统计，进度与归属可序列化回读")
    void exportsOnce() throws Exception {
        var day = now.toLocalDate();
        var query = new ReportQuery("REPAIR", day, day, "DAY", null, null, null, null, null, null,
                null, null, null, "COMPLETED", null, null, 2);
        var report = new ReportDTO("REPAIR", now, List.of(), List.of(), 35L, 2, List.of());
        var result = new ReportResult(report, List.of());
        byte[] content = new byte[]{1, 2};
        when(access.resolve("REPAIR", null, true)).thenReturn(owner);
        when(queries.export(query, owner)).thenReturn(result);
        when(workbook.write(query, result, owner.label())).thenReturn(content);
        ReportExportDTO created = service.create(query);
        assertThat(created.status()).isEqualTo("PENDING");
        var captor = ArgumentCaptor.forClass(ReportExportJob.class);
        verify(jobs, timeout(3000).times(2)).save(captor.capture());
        ReportExportJob done = captor.getValue();
        var restored = JsonUtil.readType(JsonUtil.writeAsString(done), ReportExportJob.class);
        assertThat(restored).isEqualTo(done);
        when(jobs.find(created.id())).thenReturn(Optional.of(restored));
        when(jobs.file(created.id())).thenReturn(Optional.of(content));
        assertThat(service.status(created.id()).count()).isEqualTo(35L);
        assertThat(service.status(created.id()).status()).isEqualTo("READY");
        assertThat(service.download(created.id())).isEqualTo(content);
        assertThat(service.download(created.id())).isEqualTo(content);
        verify(queries).export(query, owner);
        verify(workbook).write(query, result, owner.label());
        verify(audit, times(3)).record(any());
        verify(audit).recordSystem(any());
    }

    @Test
    @DisplayName("同车间他人、本人调岗、收回导出权限均不能使用旧任务")
    void restrictOwnerAndRange() {
        stored("READY", now.plusMinutes(10));
        when(access.resolve("REPAIR", null, true))
                .thenReturn(new Scope(3L, Set.of(5L), "一车间"))
                .thenReturn(new Scope(2L, Set.of(7L), "二车间"))
                .thenThrow(new ForbiddenException("已撤权"));
        assertThatThrownBy(() -> service.status(ID)).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> service.download(ID)).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> service.download(ID)).isInstanceOf(ForbiddenException.class);
        verify(jobs, never()).file(any());
    }

    @Test
    @DisplayName("过期、编号无效、生成未完成及文件丢失都不触发二次生成")
    void unavailable() {
        assertThatThrownBy(() -> service.download("../test")).isInstanceOf(ServiceException.class);
        verifyNoInteractions(jobs);
        stored("READY", now.minusSeconds(1));
        assertThatThrownBy(() -> service.download(ID)).hasMessageContaining("过期");
        when(access.resolve("REPAIR", null, true)).thenReturn(owner);
        stored("PENDING", now.plusMinutes(5));
        assertThatThrownBy(() -> service.download(ID)).hasMessageContaining("尚未生成");
        stored("READY", now.plusMinutes(5));
        assertThatThrownBy(() -> service.download(ID)).hasMessageContaining("过期");
        verifyNoInteractions(queries, workbook, audit);
    }

    @Test
    @DisplayName("后台生成前已撤权则登记失败，没有可下载的文件")
    void revokedWhileWaiting() {
        var day = now.toLocalDate();
        var query = new ReportQuery("REPAIR", day, day, "DAY", null, null, null, null, null, null,
                null, null, null, null, null, null, 1);
        when(access.resolve("REPAIR", null, true)).thenReturn(owner);
        when(queries.export(query, owner)).thenThrow(new ForbiddenException("岗位已变化"));
        service.create(query);
        var captor = ArgumentCaptor.forClass(ReportExportJob.class);
        verify(jobs, timeout(3000).times(2)).save(captor.capture());
        assertThat(captor.getValue().progress().status()).isEqualTo("FAILED");
        verify(jobs, never()).saveFile(any(), any());
        verifyNoInteractions(workbook);
    }

    private void stored(String status, LocalDateTime expires) {
        var progress = new ReportExportDTO(ID, status, now.minusMinutes(15), now, expires, 1L, null);
        when(jobs.find(ID)).thenReturn(Optional.of(new ReportExportJob(progress, 2L, Set.of(5L), "REPAIR", null)));
    }
}
