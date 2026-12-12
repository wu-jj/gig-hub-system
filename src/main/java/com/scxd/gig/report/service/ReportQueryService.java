package com.scxd.gig.report.service;

import com.scxd.gig.exception.ForbiddenException;
import com.scxd.gig.report.command.ReportQuery;
import com.scxd.gig.report.dto.ReportDTO;
import com.scxd.gig.report.dto.ReportResult;
import com.scxd.gig.report.service.ReportAccessService.Scope;
import com.scxd.gig.util.TimeUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 同次明细、分组、统计与轮次在同一个只读事务中查询。工作簿生成不占用数据库连接。 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class ReportQueryService {
    private final ReportAccessService access;
    private final ReportAnalysisService analysis;

    public ReportDTO query(ReportQuery query) {
        query.checkRange();
        Scope scope = access.resolve(query.domain(), query.workshopId(), false);
        return analysis.analyze(query, scope.ids(), TimeUtil.now(), false).report();
    }

    /** 排队时可能被收权或调岗，生成的文件不得改用另一个车间的数据。 */
    public ReportResult export(ReportQuery query, Scope requested) {
        query.checkRange();
        Scope scope = access.resolve(query.domain(), query.workshopId(), true);
        if (!scope.owner().equals(requested.owner()) || !scope.ids().equals(requested.ids())) {
            throw new ForbiddenException("报表授权范围已发生变化，请重新选择车间");
        }
        return analysis.analyze(query, scope.ids(), TimeUtil.now(), true);
    }
}
