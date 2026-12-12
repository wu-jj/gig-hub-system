package com.scxd.gig.report.repository;

import com.scxd.gig.debug.entity.DebugOrder;
import com.scxd.gig.purchase.entity.PurchaseOrder;
import com.scxd.gig.repair.entity.RepairOrder;
import com.scxd.gig.repair.entity.RepairRound;
import com.scxd.gig.report.command.ReportQuery;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;

import static org.mockito.Mockito.*;

/** 核对三个领域的归属字段、车间参数和东八区日历边界，不连接业务库。 */
class ReportRepositoryTest {
    private final EntityManager manager = mock(EntityManager.class);
    private final ReportRepository repository = new ReportRepository(manager);
    private static final Set<Long> SHOPS = Set.of(5L, 7L);
    private static final LocalDate START = LocalDate.of(2024, 2, 29);

    @Test
    @DisplayName("调试首派或创建、维修报修和采购提交各按本地半开区间绑定，不以完成时间筛选")
    void datesAndScope() {
        dates(DebugOrder.class, "DEBUG", "coalesce(o.firstDispatchedAt, o.createdTime)");
        dates(RepairOrder.class, "REPAIR", "o.dispatchedAt");
        dates(PurchaseOrder.class, "PURCHASE", "o.submittedAt");
    }

    @SuppressWarnings("unchecked")
    private <T> void dates(Class<T> type, String domain, String date) {
        var q = new ReportQuery(domain, START, START.plusDays(1), "DAY", null, null, null,
                null, null, null, null, null, null, null, null, null, 1);
        TypedQuery<T> statement = mock(TypedQuery.class, RETURNS_SELF);
        when(manager.createQuery(anyString(), eq(type))).thenReturn(statement);
        switch (domain) {
            case "DEBUG" -> repository.debug(q, SHOPS);
            case "REPAIR" -> repository.repairs(q, SHOPS);
            case "PURCHASE" -> repository.purchases(q, SHOPS);
        }
        verify(manager).createQuery(contains("o.workshopId in :ids and " + date + " >= :start and " + date + " < :end"), eq(type));
        verify(statement).setParameter("ids", SHOPS);
        verify(statement).setParameter("start", START.atStartOfDay());
        verify(statement).setParameter("end", LocalDate.of(2024, 3, 2).atStartOfDay());
    }

    @Test
    @DisplayName("按入选单号分批读取轮次，空选单不执行无边界明细查询")
    @SuppressWarnings("unchecked")
    void batchDetails() {
        repository.rounds(List.of());
        verifyNoInteractions(manager);
        TypedQuery<RepairRound> statement = mock(TypedQuery.class, RETURNS_SELF);
        when(manager.createQuery(anyString(), eq(RepairRound.class))).thenReturn(statement);
        List<String> numbers = IntStream.range(0, 501).mapToObj(i -> "R" + i).toList();
        repository.rounds(numbers);
        verify(statement).setParameter("numbers", numbers.subList(0, 500));
        verify(statement).setParameter("numbers", List.of("R500"));
        verify(statement, times(2)).getResultList();
    }
}
