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
import com.scxd.gig.repair.enums.RepairOrderStatus;
import com.scxd.gig.repair.repository.RepairOrderRepository;
import com.scxd.gig.repair.repository.RepairWaitRecordRepository;
import com.scxd.gig.security.authorization.BizRole;
import com.scxd.gig.security.authorization.CurrentOperatorService;
import com.scxd.gig.security.authorization.OperatorContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.junit.jupiter.api.extension.ExtendWith;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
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
        LocalDateTime now = LocalDateTime.of(2026, 12, 11, 9, 0);
        PurchaseOrder purchase = PurchaseOrder.submitted("PR-001", "PG-001", 1, null, "WO-001",
                1L, 2L, 3L, "维修员", now);
        purchase.approve(PurchaseApprovalResult.APPROVED, null, 4L, "主管", now);
        purchase.procure(4L, "主管", now, null);
        purchase.arrive(4L, "主管", now);
        when(current.current()).thenReturn(new OperatorContext(3L, "worker", "03", "维修员", 1L, 2L,
                Set.of(BizRole.REPAIRER), "APP", Set.of(100305L)));
        when(idempotency.execute(eq("request-1"), eq("PURCHASE_RECEIVE"), eq(PurchaseActionResult.class), any()))
                .thenAnswer(invocation -> invocation.<Supplier<PurchaseActionResult>>getArgument(3).get());
        when(purchases.findByPurchaseNo("PR-001")).thenReturn(Optional.of(purchase));
        when(purchases.save(purchase)).thenReturn(purchase);
        when(repairs.findByRepairNo("WO-001")).thenReturn(Optional.of(repair));
        when(repair.getRepairNo()).thenReturn("WO-001");
        when(repair.getStatus()).thenReturn(RepairOrderStatus.WAIT_CONFIRM);
        when(audit.record(any())).thenReturn(event);

        var result = service.receive(new PurchaseReceiveCommand("request-1", "PR-001", purchase.getBusinessVersion(), null));

        assertThat(result.status()).isEqualTo("RECEIVED");
        assertThat(result.repairStatus()).isEqualTo("WAIT_CONFIRM");
        verify(repair, never()).resumeRepairing();
        verify(repairs, never()).save(any());
        verify(audit).record(any());
    }
}
