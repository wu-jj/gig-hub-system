package com.scxd.gig.purchase.service;

import com.scxd.gig.audit.entity.BizEvent;
import com.scxd.gig.audit.enums.AuditBusinessType;
import com.scxd.gig.audit.service.AuditService;
import com.scxd.gig.notification.command.TodoCommand;
import com.scxd.gig.notification.enums.TodoStatus;
import com.scxd.gig.notification.enums.TodoType;
import com.scxd.gig.notification.service.NotificationService;
import com.scxd.gig.purchase.entity.PurchaseOrder;
import com.scxd.gig.purchase.enums.PurchaseApprovalResult;
import com.scxd.gig.purchase.repository.PurchaseOrderRepository;
import com.scxd.gig.repair.entity.RepairOrder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 维修交接与到货领用的联动，历史申请人不随责任转交而改变。 */
@ExtendWith(MockitoExtension.class)
class PurchaseReceiverServiceTest {

    @Mock private PurchaseOrderRepository purchases;
    @Mock private NotificationService notifications;
    @Mock private AuditService audit;
    @Mock private RepairOrder repair;
    @Mock private BizEvent event;
    @InjectMocks private PurchaseReceiverService service;

    @Test
    @DisplayName("先交接后改派，已到货物料只给新主修重开领用待办")
    void transferUnreceivedItemsWithoutChangingRequester() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 12, 20, 0);
        PurchaseOrder item = PurchaseOrder.submitted("PR-1", "PG-1", 1, null, "WO-1", 1L, 2L,
                3L, "原申请人", now);
        item.approve(PurchaseApprovalResult.APPROVED, null, 4L, "审批人", now);
        item.procure(4L, "经办人", now, null);
        item.arrive(4L, "经办人", now);
        when(repair.getRepairNo()).thenReturn("WO-1");
        when(repair.getWorkshopId()).thenReturn(2L);
        when(purchases.findLatestForRepair("WO-1", 2L, null)).thenReturn(List.of(item));
        when(audit.recordSystem(any())).thenReturn(event);
        when(audit.record(any())).thenReturn(event);

        service.transfer(repair, null, null, now, "班次结束");
        assertThat(item.getCurrentReceiverId()).isNull();
        verify(notifications).closeTodos(TodoType.PURCHASE_RECEIVE, "PR-1", TodoStatus.INVALID);
        verify(notifications, never()).openTodo(any());

        service.transfer(repair, 7L, 4L, now.plusMinutes(1), "重新派工");
        assertThat(item.getCurrentReceiverId()).isEqualTo(7L);
        assertThat(item.getRequesterId()).isEqualTo(3L);
        assertThat(item.getRequesterSnapshot()).isEqualTo("原申请人");
        verify(notifications).openTodo(new TodoCommand(7L, TodoType.PURCHASE_RECEIVE, AuditBusinessType.PURCHASE, "PR-1"));
    }
}
