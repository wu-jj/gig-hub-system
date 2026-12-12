package com.scxd.gig.repair.service;

import com.scxd.gig.exception.BusinessConflictException;
import com.scxd.gig.exception.ServiceException;
import com.scxd.gig.notification.enums.TodoStatus;
import com.scxd.gig.notification.enums.TodoType;
import com.scxd.gig.notification.service.NotificationService;
import com.scxd.gig.repair.entity.RepairAssignment;
import com.scxd.gig.repair.entity.RepairOrder;
import com.scxd.gig.repair.repository.RepairAssignmentRepository;
import com.scxd.gig.security.authentication.user.domain.UserInfo;
import com.scxd.gig.workflow.entity.EmployeeShiftSchedule;
import com.scxd.gig.workflow.repository.ShiftRepository;
import com.scxd.gig.workflow.service.DeadlineService;
import com.scxd.gig.workflow.service.RosterService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

/** 将实际班次解析与派工服务串联，检查换人时批次、提醒和待办的归属。 */
class RepairAssignmentServiceTest {

    private final RepairOrder order = RepairLifecycleTest.order();
    private final RepairAssignment original = RepairLifecycleTest.main(order);
    private final List<RepairAssignment> history = new ArrayList<>(List.of(original));
    private final LocalDateTime night = original.getAssignedAt().plusHours(12);
    private final RepairAssignmentRepository records = mock(RepairAssignmentRepository.class);
    private final ShiftRepository shifts = mock(ShiftRepository.class);
    private final DeadlineService deadlines = mock(DeadlineService.class);
    private final NotificationService notifications = mock(NotificationService.class);
    private final RepairAssignmentService service = new RepairAssignmentService(records, null,
            new RosterService(null, null, shifts, null), deadlines, notifications);

    @BeforeEach
    void historyBySequence() {
        when(records.findByRepairNoOrderByAssignmentNoAsc("WO-1")).thenReturn(history);
        when(records.save(any(RepairAssignment.class))).thenAnswer(call -> {
            RepairAssignment item = call.getArgument(0);
            ReflectionTestUtils.setField(item, "id", 8L + history.size());
            history.add(item);
            return item;
        });
    }

    @Test
    @DisplayName("跨车间夜班借人审批前发生代班，原邀请不能交给替班人或重复邀请")
    void substituteDoesNotInheritInvitation() {
        UserInfo invited = employee(6L, 5L);
        EmployeeShiftSchedule shift = nightShift(6L, 5L);
        LocalDateTime applied = night.minusHours(1);
        LocalDateTime reviewed = night.plusHours(5);
        when(shifts.future(6L, 5L, applied)).thenReturn(List.of(shift));
        when(shifts.future(6L, 5L, reviewed)).thenReturn(List.of(shift));
        RepairAssignment invitation = service.dispatch(order, invited, true, 91L, 4L, applied, false);
        assertThat(invitation.isEffective()).isFalse();
        assertThatThrownBy(() -> service.dispatch(order, invited, true, 91L, 4L, applied, false))
                .isInstanceOf(BusinessConflictException.class);
        shift.setAttendanceStatus("LEAVE");
        shift.setSubstituteId(7L);
        assertThatThrownBy(() -> service.approve(invitation, invited, reviewed)).isInstanceOf(ServiceException.class);
        assertThat(invitation.getStatus()).isEqualTo("WAIT_APPROVAL");
        assertThat(invitation.getEmployeeId()).isEqualTo(6L);
        assertThat(invitation.getAssignedAt()).isEqualTo(applied);
        assertThat(service.main(order)).isSameAs(original);
        assertThat(history).containsExactly(original, invitation);
        verifyNoInteractions(deadlines, notifications);
    }

    @Test
    @DisplayName("次日凌晨批准借人，只按实际批准时间启动一次协作计时，同人不可同时改为主修")
    void approvalStartsOneTimer() {
        UserInfo worker = employee(6L, 5L);
        EmployeeShiftSchedule shift = nightShift(6L, 5L);
        LocalDateTime approved = night.plusHours(5);
        when(shifts.future(eq(6L), eq(5L), any())).thenReturn(List.of(shift));
        RepairAssignment helper = service.dispatch(order, worker, true, 91L, 4L, night, false);
        verifyNoInteractions(deadlines);
        service.approve(helper, worker, approved);
        assertThat(helper.isEffective()).isTrue();
        assertThat(helper.getAssignedAt()).isEqualTo(approved);
        assertThat(helper.getRespondedAt()).isNull();
        assertThatThrownBy(() -> service.approve(helper, worker, approved.plusMinutes(1)))
                .isInstanceOf(BusinessConflictException.class);
        assertThatThrownBy(() -> service.dispatch(order, worker, false, 91L, 4L, approved, false))
                .isInstanceOf(BusinessConflictException.class);
        assertThat(service.main(order)).isSameAs(original);
        verify(deadlines).assigned(helper, 5L, approved);
        verifyNoMoreInteractions(deadlines);
    }

    @Test
    @DisplayName("白班主修交接后派给夜班，原班证据和在岗协作保留，连点不能多建批次")
    void replaceMainPreservesHelperAndOriginalEvidence() {
        LocalDateTime accepted = original.getAssignedAt().plusMinutes(3);
        original.accept(accepted);
        original.start(accepted.plusMinutes(2), false);
        RepairAssignment helper = service.dispatch(order, employee(6L, 2L), true, null, 4L,
                night.minusMinutes(30), false);
        helper.accept(night.minusMinutes(20));
        helper.start(night.minusMinutes(20), false);
        service.end(original, night, "HANDOVER");
        order.release();
        assertThatThrownBy(() -> service.main(order)).isInstanceOf(BusinessConflictException.class);
        UserInfo next = employee(7L, 2L);
        when(shifts.future(7L, 2L, night)).thenReturn(List.of(nightShift(7L, 2L)));
        RepairAssignment replacement = service.dispatch(order, next, false, 91L, 4L, night, false);
        assertThatThrownBy(() -> service.dispatch(order, next, false, 91L, 4L, night, false))
                .isInstanceOf(BusinessConflictException.class);
        assertThat(history).extracting(RepairAssignment::getAssignmentNo).containsExactly(1, 2, 3);
        assertThat(original.getEndedAt()).isEqualTo(night);
        assertThat(original.getRespondedAt()).isEqualTo(accepted);
        assertThat(helper.isEffective()).isTrue();
        assertThat(order.getAssigneeId()).isEqualTo(7L);
        assertThat(service.main(order)).isSameAs(replacement);
        assertThat(replacement.getScheduleId()).isEqualTo(91L);
        assertThat(replacement.getRespondedAt()).isNull();
        assertThat(replacement.getStartedAt()).isNull();
        verify(deadlines).ended(original.getId());
        verify(deadlines, never()).ended(helper.getId());
        verify(deadlines).assigned(replacement, 2L, night);
        verify(notifications).closeTodo(3L, TodoType.REPAIR_ACCEPT, "WO-1", TodoStatus.INVALID);
        verify(notifications).closeTodo(3L, TodoType.REPAIR_HANDOVER, "WO-1", TodoStatus.INVALID);
    }

    private UserInfo employee(long id, long workshop) {
        UserInfo worker = new UserInfo();
        ReflectionTestUtils.setField(worker, "id", id);
        worker.changeAuthority("E" + id, "维修员" + id, 1L, workshop, "APP");
        return worker;
    }

    private EmployeeShiftSchedule nightShift(long worker, long workshop) {
        EmployeeShiftSchedule shift = new EmployeeShiftSchedule();
        shift.setId(91L);
        shift.setWorkshopId(workshop);
        shift.setEmployeeId(worker);
        shift.setAttendanceStatus("NORMAL");
        shift.setShiftType("NIGHT");
        shift.setShiftDate(night.toLocalDate());
        shift.setStartAt(night);
        shift.setEndAt(night.plusHours(12));
        return shift;
    }
}
