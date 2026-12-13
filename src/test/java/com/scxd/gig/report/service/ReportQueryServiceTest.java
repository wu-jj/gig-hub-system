package com.scxd.gig.report.service;

import com.scxd.gig.exception.ForbiddenException;
import com.scxd.gig.exception.ServiceException;
import com.scxd.gig.report.command.ReportQuery;
import com.scxd.gig.report.dto.ReportDTO;
import com.scxd.gig.report.dto.ReportResult;
import com.scxd.gig.report.service.ReportAccessService.Scope;
import com.scxd.gig.util.TimeUtil;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 查询和异步导出都重新授权，并且完整保留原查询及下钻条件。 */
class ReportQueryServiceTest {
    private static final LocalDate DAY = LocalDate.of(2026, 12, 12);
    private final ReportAccessService access = mock(ReportAccessService.class);
    private final ReportAnalysisService analysis = mock(ReportAnalysisService.class);
    private final ReportQueryService service = new ReportQueryService(access, analysis);
    private final Scope requested = new Scope(9L, Set.of(5L, 6L), "一车间、二车间");
    private final ReportQuery query = query(DAY, DAY, null);
    private final ReportResult result = new ReportResult(new ReportDTO("REPAIR", DAY.atStartOfDay(),
            List.of(), List.of(), 0L, 2, List.of()), List.of());

    @Test
    @DisplayName("查询仅传入授权返回的车间，同一请求保留筛选和下钻条件，不触发文件整理")
    void queryUsesResolvedScope() {
        var selected = query(DAY, DAY.plusDays(1), 5L);
        var scope = new Scope(9L, Set.of(5L), "一车间");
        when(access.resolve("REPAIR", 5L, false)).thenReturn(scope);
        when(analysis.analyze(same(selected), eq(scope.ids()), any(LocalDateTime.class), eq(false))).thenReturn(result);
        LocalDateTime before = TimeUtil.now();
        assertThat(service.query(selected)).isSameAs(result.report());
        var time = ArgumentCaptor.forClass(LocalDateTime.class);
        var sequence = inOrder(access, analysis);
        sequence.verify(access).resolve("REPAIR", 5L, false);
        sequence.verify(analysis).analyze(same(selected), eq(scope.ids()), time.capture(), eq(false));
        assertThat(time.getValue()).isBetween(before, TimeUtil.now());
    }

    @Test
    @DisplayName("导出复查身份、完整授权集合和导出权，车间改名不影响同一范围")
    void exportChecksCurrentScope() {
        var current = new Scope(9L, Set.of(6L, 5L), "名称已更新");
        when(access.resolve("REPAIR", null, true)).thenReturn(current);
        when(analysis.analyze(same(query), eq(current.ids()), any(LocalDateTime.class), eq(true))).thenReturn(result);
        assertThat(service.export(query, requested)).isSameAs(result);
        var sequence = inOrder(access, analysis);
        sequence.verify(access).resolve("REPAIR", null, true);
        sequence.verify(analysis).analyze(same(query), eq(requested.ids()), any(LocalDateTime.class), eq(true));
    }

    @Test
    @DisplayName("排队后账号变化、授权缩小、扩大或换成同数量其他车间均不得读取数据")
    void scopeChangesBeforeExport() {
        for (Scope current : List.of(new Scope(8L, Set.of(5L, 6L), "原范围"),
                new Scope(9L, Set.of(5L), "缩小"),
                new Scope(9L, Set.of(5L, 6L, 7L), "扩大"),
                new Scope(9L, Set.of(5L, 7L), "替换"))) {
            when(access.resolve("REPAIR", null, true)).thenReturn(current);
            assertThatThrownBy(() -> service.export(query, requested)).isInstanceOf(ForbiddenException.class);
        }
        verifyNoInteractions(analysis);
    }

    @Test
    @DisplayName("查询或任务执行时已收权，原查询对象和提交时授权均不能绕过检查")
    void revoked() {
        when(access.resolve("REPAIR", null, false)).thenThrow(new ForbiddenException("禁止查询"));
        when(access.resolve("REPAIR", null, true)).thenThrow(new ForbiddenException("禁止导出"));
        assertThatThrownBy(() -> service.query(query)).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> service.export(query, requested)).isInstanceOf(ForbiddenException.class);
        verifyNoInteractions(analysis);
    }

    @Test
    @DisplayName("日期倒置或超过 366 个自然日时，查询和导出在读取数据前拒绝")
    void invalidDates() {
        for (LocalDate end : List.of(DAY.minusDays(1), DAY.plusDays(366))) {
            var invalid = query(DAY, end, null);
            assertThatThrownBy(() -> service.query(invalid)).isInstanceOf(ServiceException.class);
            assertThatThrownBy(() -> service.export(invalid, requested)).isInstanceOf(ServiceException.class);
        }
        verifyNoInteractions(access, analysis);
    }

    private static ReportQuery query(LocalDate start, LocalDate end, Long shop) {
        return new ReportQuery("REPAIR", start, end, "DAY", shop, null, "机床", "张师傅", null, null,
                "主轴", "EQUIPMENT", "故障", null, "EMPLOYEE", "7", 2);
    }
}
