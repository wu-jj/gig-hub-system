package com.scxd.gig.repair.service;

import com.scxd.gig.audit.entity.BizEvent;
import com.scxd.gig.audit.service.AuditService;
import com.scxd.gig.idempotency.service.IdempotencyService;
import com.scxd.gig.notification.service.NotificationService;
import com.scxd.gig.organization.entity.Machine;
import com.scxd.gig.organization.enums.AssetStatus;
import com.scxd.gig.organization.repository.MachineRepository;
import com.scxd.gig.repair.command.RepairOrderCreateCommand;
import com.scxd.gig.repair.dto.RepairActionResult;
import com.scxd.gig.repair.entity.RepairOrder;
import com.scxd.gig.repair.repository.RepairOrderRepository;
import com.scxd.gig.repair.repository.RepairRoundRepository;
import com.scxd.gig.security.authentication.user.domain.UserInfo;
import com.scxd.gig.security.authentication.role.domain.RoleInfo;
import com.scxd.gig.security.authentication.user.infrastructure.UserRepository;
import com.scxd.gig.security.authorization.BizRole;
import com.scxd.gig.security.authorization.CurrentOperatorService;
import com.scxd.gig.security.authorization.OperatorContext;
import com.scxd.gig.sequence.SequenceService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 派工时带版本字段的主单只能执行一次新增，避免二次持久化同一个业务单号。 */
@ExtendWith(MockitoExtension.class)
class RepairOrderCreateTest {

    @Mock private CurrentOperatorService current;
    @Mock private IdempotencyService idempotency;
    @Mock private MachineRepository machines;
    @Mock private Machine machine;
    @Mock private UserRepository users;
    @Mock private UserInfo worker;
    @Mock private SequenceService sequence;
    @Mock private RepairLifecycleService lifecycle;
    @Mock private RepairOrderRepository orders;
    @Mock private RepairRoundRepository rounds;
    @Mock private NotificationService notifications;
    @Mock private AuditService audit;
    @Mock private BizEvent event;
    @InjectMocks private RepairOrderService service;

    @Test
    @DisplayName("首派批次关联后一次保存主单，不重复插入同号工单")
    void dispatchPersistsOnce() {
        OperatorContext operator = new OperatorContext(4L, "director", "04", "主任", 1L, 2L,
                Set.of(BizRole.WORKSHOP_DIRECTOR), "APP", Set.of(100201L));
        when(current.current()).thenReturn(operator);
        when(idempotency.executeReserved(eq("request"), eq("REPAIR_CREATE"), eq(operator),
                eq(RepairActionResult.class), any()))
                .thenAnswer(call -> call.<Supplier<RepairActionResult>>getArgument(4).get());
        when(machines.findById(7L)).thenReturn(Optional.of(machine));
        when(machine.getId()).thenReturn(7L);
        when(machine.getName()).thenReturn("机床");
        when(machine.getCode()).thenReturn("M01");
        when(machine.getWorkshopId()).thenReturn(2L);
        when(machine.getFactoryId()).thenReturn(1L);
        when(machine.getStatus()).thenReturn(AssetStatus.ENABLED);
        when(users.findEnabledByWorkshopAndRoleIds(2L, List.of(BizRole.REPAIRER.getRoleId())))
                .thenReturn(List.of(worker));
        when(worker.getId()).thenReturn(3L);
        RoleInfo repairer = new RoleInfo();
        repairer.setRoleId(BizRole.REPAIRER.getRoleId());
        when(worker.getRoles()).thenReturn(Set.of(repairer));
        when(worker.isEnabled()).thenReturn(true);
        when(worker.getWorkshopId()).thenReturn(2L);
        when(worker.getAuthorityCodes(Set.of(repairer))).thenReturn(List.of(100210L));
        when(worker.displayLabel()).thenReturn("主修");
        when(sequence.nextOrderNo()).thenReturn("WO-1");
        when(orders.saveAndFlush(any(RepairOrder.class))).thenAnswer(call -> call.getArgument(0));
        when(audit.record(any())).thenReturn(event);
        when(event.getOperationNo()).thenReturn("OP-1");

        RepairActionResult created = service.create(new RepairOrderCreateCommand("request", "EQUIPMENT", 7L,
                null, null, null, null, "机床异响", null, "NORMAL", null, null, "DESIGNATED", 3L, 12L, null));

        assertThat(created.repairNo()).isEqualTo("WO-1");
        assertThat(created.status()).isEqualTo("WAIT_ACCEPT");
        verify(lifecycle).dispatch(any(), eq(worker), eq(12L), any());
        verify(orders).saveAndFlush(any());
        verify(orders, never()).save(any());
        verify(rounds).save(any());
    }
}
