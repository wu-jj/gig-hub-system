package com.scxd.gig.repair.service;

import com.scxd.gig.audit.enums.AuditBusinessType;
import com.scxd.gig.audit.repository.BizEventRepository;
import com.scxd.gig.repair.access.RepairWorkflowAccess;
import com.scxd.gig.repair.entity.RepairAssignment;
import com.scxd.gig.repair.entity.RepairOrder;
import com.scxd.gig.security.authentication.user.infrastructure.UserRepository;
import com.scxd.gig.security.authorization.OperatorContext;
import com.scxd.gig.workflow.entity.EmployeeShiftSchedule;
import com.scxd.gig.workflow.repository.ShiftRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RepairWorkflowQueryServiceTest {
    private static final LocalDateTime START = LocalDateTime.of(2026, 12, 31, 20, 0);
    private final RepairOrder order = RepairLifecycleTest.order();
    private final RepairAssignment main = RepairLifecycleTest.main(order);
    @Mock private BizEventRepository events;
    @Mock private RepairAssignmentService assignments;
    @Mock private RepairExceptionService exceptions;
    @Mock private RepairWorkflowAccess access;
    @Mock private UserRepository users;
    @Mock private ShiftRepository shifts;
    @Mock private OperatorContext operator;
    @InjectMocks private RepairWorkflowQueryService query;

    @Test
    @DisplayName("同号事件只按本维修单、当前操作者和本阶段判定是否已接管")
    void takeOverOnlyCountsCurrentRepair() {
        when(operator.userId()).thenReturn(6L);
        when(assignments.history(order)).thenReturn(List.of(main));
        when(access.actions(operator, order, List.of(main), false, false, false))
                .thenReturn(List.of("TAKE_OVER", "REASSIGN"));
        when(events.existsByBusinessTypeAndBusinessNoAndActionAndOperatorIdAndOccurredAtGreaterThanEqual(
                AuditBusinessType.REPAIR, order.getRepairNo(), "TAKE_OVER", 6L, order.getStatusChangedAt()))
                .thenReturn(false, true);
        assertThat(query.view(order, operator, false).actions()).containsExactly("TAKE_OVER", "REASSIGN");
        assertThat(query.view(order, operator, false).actions()).containsExactly("REASSIGN");
    }

    @Test
    @DisplayName("按批次批量匹配主修与替班协作，跨年夜班保留真实下班日，回执互不影响")
    void shiftsAndReceiptsFollowAssignment() {
        RepairAssignment helper = helper(91L);
        main.start(START, true);
        helper.accept(START.plusMinutes(2));
        when(assignments.history(order)).thenReturn(List.of(main, helper));
        EmployeeShiftSchedule night = shift(90L, 3L);
        EmployeeShiftSchedule substitute = shift(91L, 7L);
        substitute.setAttendanceStatus("LEAVE");
        substitute.setSubstituteId(5L);
        substitute.setShiftType("TEMP");
        when(shifts.findAllById(Set.of(90L, 91L))).thenReturn(List.of(substitute, night));

        var rows = query.detailView(order, operator, false).assignments();
        verify(shifts).findAllById(Set.of(90L, 91L));
        assertThat(rows.get(0).shift().shiftType()).isEqualTo("NIGHT");
        assertThat(rows.get(0).shift().startAt()).isEqualTo(START);
        assertThat(rows.get(0).shift().endAt()).isEqualTo(START.plusHours(12));
        assertThat(rows.get(0).respondedAt()).isNull();
        assertThat(rows.get(0).receiptStatus()).isEqualTo("PENDING");
        assertThat(rows.get(rows.size() - 1).shift().substituted()).isTrue();
        assertThat(rows.get(rows.size() - 1).employeeId()).isEqualTo(5L);
        assertThat(rows.get(rows.size() - 1).respondedAt()).isEqualTo(START.plusMinutes(2));
    }

    @Test
    @DisplayName("旧批次未排班、记录缺失或执行人变更均不套用他人班次，写动作不读取排班")
    void absentOrReassignedShiftIsNotInferred() {
        when(assignments.history(order)).thenReturn(List.of(main, helper(null)));
        query.view(order, operator, false);
        verifyNoInteractions(shifts);
        when(shifts.findAllById(Set.of(90L))).thenReturn(List.of(shift(90L, 5L))).thenReturn(List.of());
        assertThat(query.detailView(order, operator, false).assignments()).allMatch(row -> row.shift() == null);
        assertThat(query.detailView(order, operator, false).assignments()).allMatch(row -> row.shift() == null);
    }

    private RepairAssignment helper(Long scheduleId) {
        RepairAssignment row = RepairAssignment.dispatch(order, 2, 5L, true, scheduleId, 4L, START, false);
        ReflectionTestUtils.setField(row, "id", 9L);
        return row;
    }

    private EmployeeShiftSchedule shift(Long id, Long employeeId) {
        EmployeeShiftSchedule shift = new EmployeeShiftSchedule();
        shift.setId(id);
        shift.setEmployeeId(employeeId);
        shift.setAttendanceStatus("NORMAL");
        shift.setShiftType("NIGHT");
        shift.setStartAt(START);
        shift.setEndAt(START.plusHours(12));
        return shift;
    }
}
