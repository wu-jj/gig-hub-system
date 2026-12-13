package com.scxd.gig.report.service;

import com.scxd.gig.exception.ServiceException;
import com.scxd.gig.report.command.ReportQuery;
import com.scxd.gig.report.dto.ReportResult;
import com.scxd.gig.report.repository.ReportRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.Set;

/** 单次只读事务中完成全部汇总与下钻。授权范围为空时不执行任何数据查询。 */
@Service
@RequiredArgsConstructor
public class ReportAnalysisService {
    private final ReportRepository repository;

    public ReportResult analyze(ReportQuery query, Set<Long> workshopIds, LocalDateTime asOf, boolean export) {
        Set<Long> ids = query.workshopId() == null ? workshopIds
                : workshopIds.contains(query.workshopId()) ? Set.of(query.workshopId()) : Set.of();
        Map<Long, String> workshops = ids.isEmpty() ? Map.of() : repository.workshops(ids);
        return switch (query.domain()) {
            case "DEBUG" -> new DebugReport(repository, workshops).analyze(query, asOf, export);
            case "REPAIR" -> new RepairReport(repository, workshops).analyze(query, asOf, export);
            case "PURCHASE" -> new PurchaseReport(repository, workshops).analyze(query, asOf, export);
            default -> throw new ServiceException("未知的报表类型");
        };
    }
}
