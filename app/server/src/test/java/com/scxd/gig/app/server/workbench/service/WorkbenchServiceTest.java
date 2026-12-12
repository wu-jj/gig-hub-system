package com.scxd.gig.app.server.workbench.service;

import com.scxd.gig.app.server.security.AppDirectorAccess;
import com.scxd.gig.app.server.workbench.dto.WorkbenchGroupsDTO.DateGroup;
import com.scxd.gig.app.server.workbench.dto.WorkbenchOrdersDTO.Order;
import com.scxd.gig.app.server.workbench.repository.WorkbenchOrderRepository;
import com.scxd.gig.app.server.workbench.repository.WorkbenchOrderRepository.Cursor;
import com.scxd.gig.app.server.workbench.repository.WorkbenchOrderRepository.Filter;
import com.scxd.gig.app.server.workbench.repository.WorkbenchOrderRepository.PendingCounts;
import com.scxd.gig.app.server.workbench.repository.WorkbenchOrderRepository.PositionedOrder;
import com.scxd.gig.app.server.workbench.service.WorkbenchService.Type;
import com.scxd.gig.exception.ForbiddenException;
import com.scxd.gig.exception.ServiceException;
import com.scxd.gig.security.authorization.BizRole;
import com.scxd.gig.security.authorization.CurrentOperatorService;
import com.scxd.gig.security.authorization.OperatorContext;
import com.scxd.gig.security.authorization.WorkOrderPermissions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class WorkbenchServiceTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 10);

    private final CurrentOperatorService current = mock(CurrentOperatorService.class);
    private final WorkbenchOrderRepository repository = mock(WorkbenchOrderRepository.class);
    private final WorkbenchService workbench = new WorkbenchService(new AppDirectorAccess(current), repository);

    @Test
    @DisplayName("仅统计主任当前车间，业务状态筛选不影响待办摘要")
    void readsFilteredCountsAndWorkshopPendingSummary() {
        when(current.current()).thenReturn(director(27L));
        Filter waitingForInspection = new Filter(27L, true, false, "WAIT_INSPECT");
        when(repository.findGroups(waitingForInspection, DAY.minusDays(1), DAY)).thenReturn(List.of(
                new DateGroup(DAY, 43), new DateGroup(DAY.minusDays(1), 2)));
        when(repository.countPending(27L)).thenReturn(new PendingCounts(18, 51));

        var workbenchGroups = workbench.groups(Type.ALL, "wait_inspect", DAY.minusDays(1), DAY);

        assertThat(workbenchGroups.total()).isEqualTo(45);
        assertThat(workbenchGroups.groups()).containsExactly(new DateGroup(DAY, 43), new DateGroup(DAY.minusDays(1), 2));
        assertThat(workbenchGroups.waitAcceptCount()).isEqualTo(18);
        assertThat(workbenchGroups.waitInspectCount()).isEqualTo(51);
    }

    @Test
    @DisplayName("同一时间的调试和维修订单能够续查，其他筛选及车间不能复用游标")
    void continuesAtLastReturnedOrderAndRejectsChangedScope() {
        when(current.current()).thenReturn(director(27L));
        Filter filter = new Filter(27L, true, true, "WAIT_ACCEPT");
        LocalDateTime time = DAY.atTime(8, 0);
        PositionedOrder debug = positioned(9L, "DEBUG", "调试单", time);
        PositionedOrder repair = positioned(9L, "REPAIR", "维修单", time);
        when(repository.findOrders(filter, DAY, null, 2)).thenReturn(List.of(debug, repair));
        when(repository.findOrders(filter, DAY, debug.cursor(), 2)).thenReturn(List.of(repair));

        var first = workbench.orders(Type.ALL, "WAIT_ACCEPT", DAY, null, 1);
        var second = workbench.orders(Type.ALL, "WAIT_ACCEPT", DAY, first.nextCursor(), 1);

        assertThat(first.items()).containsExactly(debug.order());
        assertThat(first.nextCursor()).isNotBlank();
        assertThat(second.items()).containsExactly(repair.order());
        assertThat(second.nextCursor()).isNull();
        assertThatThrownBy(() -> workbench.orders(Type.ALL, null, DAY, first.nextCursor(), 1))
                .isInstanceOf(ServiceException.class);
        when(current.current()).thenReturn(director(28L));
        assertThatThrownBy(() -> workbench.orders(Type.ALL, "WAIT_ACCEPT", DAY, first.nextCursor(), 1))
                .isInstanceOf(ServiceException.class);
    }

    @Test
    @DisplayName("管理员无主任岗位以及主任欠缺维修查询权限时均不能访问工作台")
    void deniesMissingRoleOrPermissionBeforeQuery() {
        when(current.current()).thenReturn(new OperatorContext(1L, "admin", null, null, 2L, 27L,
                Set.of(BizRole.ADMIN), "APP", WorkOrderPermissions.WORKSHOP_WORKBENCH));
        assertThatThrownBy(() -> workbench.groups(Type.ALL, null, null, null)).isInstanceOf(ForbiddenException.class);
        when(current.current()).thenReturn(new OperatorContext(1L, "director", null, null, 2L, 27L,
                Set.of(BizRole.WORKSHOP_DIRECTOR), "APP", Set.of(100111L)));
        assertThatThrownBy(() -> workbench.groups(Type.DEBUG, null, null, null)).isInstanceOf(ForbiddenException.class);
        verifyNoInteractions(repository);
    }

    private OperatorContext director(Long workshopId) {
        return new OperatorContext(1L, "director", null, null, 2L, workshopId,
                Set.of(BizRole.ADMIN, BizRole.WORKSHOP_DIRECTOR), "APP", WorkOrderPermissions.WORKSHOP_WORKBENCH);
    }

    private PositionedOrder positioned(long id, String type, String number, LocalDateTime time) {
        Order order = new Order(type, number, "WAIT_ACCEPT", time, null, null, null, null, null, null, null, null);
        return new PositionedOrder(order, new Cursor(time, time.minusHours(8), type, id));
    }
}
