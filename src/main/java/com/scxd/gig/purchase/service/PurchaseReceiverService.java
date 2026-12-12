package com.scxd.gig.purchase.service;

import com.scxd.gig.audit.command.AuditCommand;
import com.scxd.gig.audit.entity.BizEvent;
import com.scxd.gig.audit.enums.AuditBusinessType;
import com.scxd.gig.audit.service.AuditService;
import com.scxd.gig.notification.command.NotifyCommand;
import com.scxd.gig.notification.command.TodoCommand;
import com.scxd.gig.notification.enums.MessageType;
import com.scxd.gig.notification.enums.TodoStatus;
import com.scxd.gig.notification.enums.TodoType;
import com.scxd.gig.notification.service.NotificationService;
import com.scxd.gig.purchase.entity.PurchaseOrder;
import com.scxd.gig.purchase.enums.PurchaseOrderStatus;
import com.scxd.gig.purchase.repository.PurchaseOrderRepository;
import com.scxd.gig.repair.entity.RepairOrder;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

/** 维修交接联动采购，申请人不变，未办结的领用权只交给新的主修。 */
@Service
@RequiredArgsConstructor
public class PurchaseReceiverService {

    private final PurchaseOrderRepository purchases;
    private final NotificationService notifications;
    private final AuditService audit;

    /** 与改派同事务。已到货版本同步转交待办，驳回版本仅更新重新申报责任人。 */
    @Transactional(propagation = Propagation.MANDATORY)
    public void transfer(RepairOrder repair, Long receiverId, Long operatorId, LocalDateTime now, String reason) {
        for (PurchaseOrder item : purchases.findLatestForRepair(repair.getRepairNo(), repair.getWorkshopId(), null)) {
            if (item.getStatus() == PurchaseOrderStatus.RECEIVED || Objects.equals(receiverId, item.getCurrentReceiverId())) {
                continue;
            }
            Long previous = item.getCurrentReceiverId();
            item.transferReceiver(receiverId, operatorId, now);
            AuditCommand command = AuditCommand.builder().businessType(AuditBusinessType.PURCHASE)
                    .businessNo(item.getPurchaseNo()).action("TRANSFER_RECEIVER").reason(reason)
                    .targetRecord(repair.getRepairNo()).occurredAt(now)
                    .detail("原领用人：" + previous + "；新领用人：" + receiverId).build();
            BizEvent event = operatorId == null ? audit.recordSystem(command) : audit.record(command);
            if (item.getStatus() != PurchaseOrderStatus.ARRIVED) {
                continue;
            }
            notifications.closeTodos(TodoType.PURCHASE_RECEIVE, item.getPurchaseNo(), TodoStatus.INVALID);
            if (receiverId != null) {
                notifications.openTodo(new TodoCommand(receiverId, TodoType.PURCHASE_RECEIVE,
                        AuditBusinessType.PURCHASE, item.getPurchaseNo()));
                notifications.notify(NotifyCommand.builder().eventNo(event.getOperationNo())
                        .recipientIds(List.of(receiverId)).type(MessageType.PURCHASE_ARRIVED)
                        .bizType(AuditBusinessType.PURCHASE).bizNo(item.getPurchaseNo())
                        .roundNo(repair.getCurrentRoundNo()).version(item.getVersion())
                        .title("交接物料待领用").summary(item.getPurchaseNo() + " 已到货，请确认领用").build());
            }
        }
    }
}
