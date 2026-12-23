package com.scxd.gig.purchase.service;

import com.scxd.gig.audit.entity.BizEvent;
import com.scxd.gig.audit.service.AuditService;
import com.scxd.gig.idempotency.service.IdempotencyService;
import com.scxd.gig.notification.service.NotificationService;
import com.scxd.gig.purchase.command.PurchaseReceiveCommand;
import com.scxd.gig.purchase.dto.PurchaseActionResult;
import com.scxd.gig.purchase.entity.PurchaseOrder;
import com.scxd.gig.purchase.enums.PurchaseApprovalResult;
import com.scxd.gig.purchase.repository.PurchaseOrderRepository;
import com.scxd.gig.repair.entity.RepairOrder;
import com.scxd.gig.repair.entity.RepairWaitRecord;
import com.scxd.gig.repair.enums.RepairOrderStatus;
import com.scxd.gig.repair.repository.RepairOrderRepository;
import com.scxd.gig.repair.repository.RepairWaitRecordRepository;
import com.scxd.gig.security.authorization.BizRole;
import com.scxd.gig.security.authorization.CurrentOperatorService;
import com.scxd.gig.security.authorization.OperatorContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.junit.jupiter.api.extension.ExtendWith;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PurchaseReceiveTest {

    @Mock private PurchaseOrderRepository purchases;
    @Mock private RepairOrderRepository repairs;
    @Mock private RepairWaitRecordRepository waits;
    @Mock private CurrentOperatorService current;
    @Mock private IdempotencyService idempotency;
    @Mock private AuditService audit;
    @Mock private NotificationService notifications;
    @Mock private RepairOrder repair;
    @Mock private BizEvent event;
    @InjectMocks private PurchaseOrderService service;

    @Test
    @DisplayName("手工恢复后的补领不把待主任确认回退为维修中")
    void lateReceiptPreservesWaitingForConfirmation() {
        var result = receive(1, RepairOrderStatus.WAIT_CONFIRM, List.of());
        assertThat(result.status()).isEqualTo("RECEIVED");
        assertThat(result.repairStatus()).isEqualTo("WAIT_CONFIRM");
        verify(repair, never()).transition(any(), any(), any());
        verify(repairs, never()).save(any());
        verify(audit).record(any());
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3})
    @DisplayName("首版、驳回重提及连续驳回后领用均结束整组待料并恢复维修")
    void receiptEndsRejectedVersions(int version) {
        List<RepairWaitRecord> records = new ArrayList<>();
        for (int i = 1; i <= version; i++) {
            records.add(waitFor("PR-" + i, 2));
        }
        receive(version, RepairOrderStatus.PURCHASING, records);
        assertThat(records).allSatisfy(record -> {
            assertThat(record.getEndedAt()).isNotNull().isEqualTo(records.get(0).getEndedAt());
            assertThat(record.getEndedBy()).isEqualTo(3L);
        });
        verify(repair).transition(eq(RepairOrderStatus.REPAIRING), any(), any());
        verify(repairs).save(repair);
        verify(audit, times(2)).record(any());
    }

    @Test
    @DisplayName("同单其他采购组仍待料时维持采购中")
    void anotherGroupStillWaiting() {
        var rejected = waitFor("PR-1", 2);
        var arrived = waitFor("PR-2", 2);
        var other = waitFor("OTHER", 2);
        receive(2, RepairOrderStatus.PURCHASING, List.of(rejected, arrived, other));
        assertThat(rejected.isOpen()).isFalse();
        assertThat(arrived.isOpen()).isFalse();
        assertThat(other.isOpen()).isTrue();
        verify(repair, never()).transition(any(), any(), any());
    }

    @Test
    @DisplayName("本轮领用不关闭其他轮次的待料")
    void previousRoundIsUntouched() {
        var previous = waitFor("PR-1", 1);
        var arrived = waitFor("PR-2", 2);
        receive(2, RepairOrderStatus.PURCHASING, List.of(previous, arrived));
        assertThat(previous.isOpen()).isTrue();
        assertThat(arrived.isOpen()).isFalse();
        verify(repairs, never()).save(any());
    }

    private RepairWaitRecord waitFor(String no, int round) {
        return RepairWaitRecord.of("WO-001", round, no, LocalDateTime.of(2024, 1, 1, 9, 0), 3L, no);
    }

    private PurchaseActionResult receive(int version, RepairOrderStatus status, List<RepairWaitRecord> records) {
        LocalDateTime now = LocalDateTime.of(2024, 1, 1, 9, 0);
        List<PurchaseOrder> group = new ArrayList<>();
        for (int i = 1; i <= version; i++) {
            var item = PurchaseOrder.submitted("PR-" + i, "PG-001", i, i == 1 ? null : "PR-" + (i - 1),
                    "WO-001", 1L, 2L, 3L, "维修员", now);
            if (i < version) {
                item.approve(PurchaseApprovalResult.REJECTED, "需修改", 4L, "主任", now);
            }
            group.add(item);
        }
        if (version > 1) {
            when(purchases.findByGroupNoOrderByVersionAsc("PG-001")).thenReturn(group);
        }
        if (!records.isEmpty()) {
            when(repair.getCurrentRoundNo()).thenReturn(2);
        }
        when(waits.findByRepairNoAndEndedAtIsNullOrderByStartedAtAscIdAsc("WO-001"))
                .thenAnswer(invocation -> records.stream().filter(RepairWaitRecord::isOpen).toList());
        PurchaseOrder purchase = group.get(group.size() - 1);
        purchase.approve(PurchaseApprovalResult.APPROVED, null, 4L, "主管", now);
        purchase.procure(4L, "主管", now, null);
        purchase.arrive(4L, "主管", now);
        when(current.current()).thenReturn(new OperatorContext(3L, "worker", "03", "维修员", 1L, 2L,
                Set.of(BizRole.REPAIRER), "APP", Set.of(100305L)));
        when(idempotency.execute(eq("request-1"), eq("PURCHASE_RECEIVE"), eq(PurchaseActionResult.class), any()))
                .thenAnswer(invocation -> invocation.<Supplier<PurchaseActionResult>>getArgument(3).get());
        when(purchases.findByPurchaseNo(purchase.getPurchaseNo())).thenReturn(Optional.of(purchase));
        when(purchases.save(purchase)).thenReturn(purchase);
        when(repairs.findByRepairNo("WO-001")).thenReturn(Optional.of(repair));
        when(repair.getRepairNo()).thenReturn("WO-001");
        when(repair.getStatus()).thenReturn(status);
        when(audit.record(any())).thenReturn(event);

        return service.receive(new PurchaseReceiveCommand("request-1", purchase.getPurchaseNo(), purchase.getBusinessVersion(), null));
    }
}
