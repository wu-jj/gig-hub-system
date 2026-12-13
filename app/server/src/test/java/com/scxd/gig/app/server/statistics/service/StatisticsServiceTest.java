package com.scxd.gig.app.server.statistics.service;

import com.scxd.gig.app.server.security.AppDirectorAccess;
import com.scxd.gig.app.server.security.AppDirectorAccess.StatisticsScope;
import com.scxd.gig.app.server.statistics.dto.StatisticsQuery;
import com.scxd.gig.app.server.statistics.enums.StatisticsMetric;
import com.scxd.gig.app.server.statistics.enums.StatisticsPeriod;
import com.scxd.gig.app.server.statistics.repository.StatisticsRepository;
import com.scxd.gig.exception.ForbiddenException;
import com.scxd.gig.exception.ServiceException;
import com.scxd.gig.security.authorization.BizRole;
import com.scxd.gig.security.authorization.CurrentOperatorService;
import com.scxd.gig.security.authorization.OperatorContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.Set;

import static com.scxd.gig.security.authorization.BizRole.*;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

/** 真实统计岗位校验与日月边界，非法查询不得进入统计仓储。 */
class StatisticsServiceTest {
    private static final LocalDate DAY = LocalDate.of(2024, 2, 29);
    private final CurrentOperatorService current = mock(CurrentOperatorService.class);
    private final StatisticsRepository repository = mock(StatisticsRepository.class);
    private final StatisticsService service = new StatisticsService(new AppDirectorAccess(current), repository);

    @Test
    @DisplayName("调试员仅查本人，闰月包含末日且次月零点排除")
    void debuggerMonth() {
        login(DEBUGGER);
        var query = query(StatisticsPeriod.MONTH, 7L, "PENDING_PREP", 3L);
        service.query(true, query);
        verify(repository).query(true, query, new StatisticsScope(12L, 7L), DAY.withDayOfMonth(1), DAY.plusDays(1), 1);
    }

    @Test
    @DisplayName("维修员仅查本人，维修主管和主任可以按本车间主修筛选")
    void repairScopes() {
        login(REPAIRER);
        var personal = query(StatisticsPeriod.DAY, null, "WAIT_COORDINATION", null);
        service.query(false, personal);
        verify(repository).query(false, personal, new StatisticsScope(12L, 7L), DAY, DAY.plusDays(1), 1);
        var colleague = query(StatisticsPeriod.DAY, 9L, "SUCCESS", null);
        assertThatThrownBy(() -> service.query(false, colleague)).isInstanceOf(ForbiddenException.class);
        login(REPAIR_SUPERVISOR);
        service.query(false, colleague);
        login(WORKSHOP_DIRECTOR);
        service.query(false, colleague);
        verify(repository, times(2)).query(false, colleague, new StatisticsScope(12L, null), DAY, DAY.plusDays(1), 1);
    }

    @Test
    @DisplayName("领导监控、检验和跨业务线岗位均不增加统计权限")
    void rejectUnrelatedRoles() {
        for (BizRole role : Set.of(PRODUCTION_MANAGER, FACTORY_DIRECTOR, INSPECTOR, ADMIN)) {
            login(role);
            assertThatThrownBy(() -> service.query(true, query(null, null, null, null))).isInstanceOf(ForbiddenException.class);
            assertThatThrownBy(() -> service.query(false, query(null, null, null, null))).isInstanceOf(ForbiddenException.class);
        }
        login(REPAIR_SUPERVISOR);
        assertThatThrownBy(() -> service.query(true, query(null, null, null, null))).isInstanceOf(ForbiddenException.class);
        verifyNoInteractions(repository);
    }

    @Test
    @DisplayName("拒绝另一业务线状态、错误产线条件及无效人员编号")
    void rejectsInvalidFilters() {
        login(WORKSHOP_DIRECTOR);
        assertThatThrownBy(() -> service.query(true, query(null, null, "SUCCESS", null))).isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> service.query(false, query(null, null, "QUALIFIED", null))).isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> service.query(false, query(null, null, null, 3L))).isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> service.query(true, query(null, 0L, null, null))).isInstanceOf(ServiceException.class);
        verifyNoInteractions(repository);
    }

    private void login(BizRole role) {
        when(current.current()).thenReturn(new OperatorContext(7L, "user", null, null, 5L, 12L,
                Set.of(role), "APP", Set.of(100111L, 100207L, 100216L, 100219L)));
    }

    private StatisticsQuery query(StatisticsPeriod period, Long person, String status, Long line) {
        return new StatisticsQuery(DAY, period, StatisticsMetric.TOTAL, null, null, person, null, null, null, line, status);
    }
}
