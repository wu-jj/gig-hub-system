package com.scxd.gig.app.server.statistics.service;

import com.scxd.gig.app.server.security.AppDirectorAccess;
import com.scxd.gig.app.server.statistics.dto.StatisticsQuery;
import com.scxd.gig.app.server.statistics.dto.StatisticsSummary;
import com.scxd.gig.app.server.statistics.enums.StatisticsPeriod;
import com.scxd.gig.app.server.statistics.repository.StatisticsRepository;
import com.scxd.gig.debug.enums.DebugOrderStatus;
import com.scxd.gig.exception.ForbiddenException;
import com.scxd.gig.exception.ServiceException;
import com.scxd.gig.repair.enums.RepairOrderStatus;
import com.scxd.gig.util.TimeUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

/** 校验角色与业务日历范围，在同一快照查询摘要及下钻。 */
@Service
@RequiredArgsConstructor
public class StatisticsService {

    private final AppDirectorAccess access;
    private final StatisticsRepository repository;

    /** 所有查询先限定车间，个人岗位再限定实际任务归属。 */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public StatisticsSummary query(boolean debug, StatisticsQuery query) {
        var scope = access.requireStatistics(debug);
        if (query.assigneeId() != null && query.assigneeId() <= 0) {
            throw new ServiceException("请选择有效的人员编号");
        }
        if (scope.assigneeId() != null && query.assigneeId() != null && !scope.assigneeId().equals(query.assigneeId())) {
            throw new ForbiddenException("个人统计只能查询本人");
        }
        if (query.lineId() != null && (!debug || query.lineId() <= 0)) {
            throw new ServiceException("产线筛选仅适用于调试统计，请选择有效产线");
        }
        if (debug) {
            DebugOrderStatus.of(query.status());
        } else {
            RepairOrderStatus.of(query.status());
        }
        LocalDate selected = query.date() == null ? TimeUtil.today() : query.date();
        boolean monthly = query.period() == StatisticsPeriod.MONTH;
        LocalDate start = monthly ? selected.withDayOfMonth(1) : selected;
        LocalDate before = monthly ? start.plusMonths(1) : start.plusDays(1);
        int page = query.page() == null ? 1 : query.page();
        if (page < 1) {
            throw new ServiceException("页码至少为 1");
        }
        return repository.query(debug, query, scope, start, before, page);
    }
}
