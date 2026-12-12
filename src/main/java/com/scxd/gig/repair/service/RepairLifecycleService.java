package com.scxd.gig.repair.service;

import com.scxd.gig.exception.ServiceException;
import com.scxd.gig.notification.enums.TodoStatus;
import com.scxd.gig.notification.enums.TodoType;
import com.scxd.gig.notification.service.NotificationService;
import com.scxd.gig.purchase.service.PurchaseReceiverService;
import com.scxd.gig.repair.entity.RepairAssignment;
import com.scxd.gig.repair.entity.RepairException;
import com.scxd.gig.repair.entity.RepairOrder;
import com.scxd.gig.repair.enums.RepairOrderStatus;
import com.scxd.gig.repair.repository.RepairOrderRepository;
import com.scxd.gig.security.authentication.user.domain.UserInfo;
import com.scxd.gig.workflow.service.DeadlineService;
import com.scxd.gig.workflow.service.RosterService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

/** 原维修流程与派工批次、异常、班次时限的衔接，所有操作均参加原工单事务。 */
@Service
@RequiredArgsConstructor
public class RepairLifecycleService {

    private final RepairOrderRepository orders;
    private final RepairAssignmentService assignments;
    private final RepairExceptionService problems;
    private final RosterService roster;
    private final DeadlineService deadlines;
    private final NotificationService notifications;
    private final PurchaseReceiverService receivers;

    /** 复发另开工单，重复报修作废时关联有效原单。防止借关联单号访问其他车间。 */
    void relate(RepairOrder order, String originalNo, boolean recurrence) {
        if (!StringUtils.hasText(originalNo)) {
            return;
        }
        RepairOrder original = orders.findByRepairNo(originalNo.trim())
                .filter(item -> !Objects.equals(item.getRepairNo(), order.getRepairNo()))
                .filter(item -> Objects.equals(item.getWorkshopId(), order.getWorkshopId()))
                .filter(item -> Objects.equals(item.getMachineId(), order.getMachineId())
                        && Objects.equals(item.getFixtureAssetId(), order.getFixtureAssetId()))
                .filter(item -> recurrence ? item.getStatus() == RepairOrderStatus.SUCCESS
                        : item.getStatus() != RepairOrderStatus.VOIDED)
                .orElseThrow(() -> new ServiceException("请关联本车间同一报修对象的有效原单，复发须关联已修复单"));
        order.relate(original.getRepairNo());
    }

    void dispatch(RepairOrder order, UserInfo worker, Long shift, LocalDateTime now) {
        assignments.dispatch(order, worker, false, shift, order.getDispatchedBy(), now, false);
    }

    /** 超时后本人仍可在尚未改派时接单，保留原超时异常并结束升级计时。 */
    void accept(RepairOrder order, Long employeeId, LocalDateTime now) {
        RepairAssignment item = assignments.main(order);
        item.accept(now);
        assignments.responded(item);
        problems.resolveFor(order, item.getId(), "ACCEPT", "维修员本人已接单", employeeId, now, false);
        order.accept(now);
        order.transition(RepairOrderStatus.ACCEPTED, null, now);
    }

    /** 报工即结束本轮在岗占用，验收由当班主任接续，计时从申请时刻开始。 */
    Long requestConfirmation(RepairOrder order, Long employeeId, LocalDateTime now) {
        finishParticipation(order, employeeId, "REQUEST_CONFIRM", "已提交本轮验收", now);
        Long handler = roster.confirmationLeader(employeeId, order.getWorkshopId(), now);
        order.transition(RepairOrderStatus.WAIT_CONFIRM, handler, now);
        deadlines.escalation(order.getRepairNo(), order.getCurrentRoundNo().longValue(), true, handler, order.getWorkshopId(), now);
        return handler;
    }

    /** 新旧轮次分别计时，确认不通过也必须取消上一轮验收的所有提醒。 */
    RepairException confirm(RepairOrder order, boolean success, Long operator, LocalDateTime now) {
        deadlines.resolved(order.getRepairNo(), order.getCurrentRoundNo().longValue(), true);
        if (success) {
            order.confirmSuccess(now);
            order.transition(RepairOrderStatus.SUCCESS, null, now);
            deadlines.cancelAll(order.getRepairNo());
            return null;
        }
        RepairAssignment previous = assignments.main(order);
        order.confirmRework(order.getCurrentRoundNo() + 1);
        UserInfo worker = assignments.availableForRework(order, now);
        if (worker == null) {
            // 原主修离职、调离或请假时仍要固化本轮验收结论，不能让原单停在待验收。
            RepairException handover = problems.report(previous, "HANDOVER", operator, order.getWorkshopId(), now);
            order.release();
            order.transition(RepairOrderStatus.WAIT_HANDOVER, handover.getHandlerId(), now);
            receivers.transfer(order, null, operator, now, "原维修员无法继续返工，等待重新派工");
            return handover;
        }
        order.transition(RepairOrderStatus.REWORKING, null, now);
        assignments.dispatch(order, worker, false, null, operator, now, true);
        return null;
    }

    void voidOrder(RepairOrder order, String reason, Long operator, LocalDateTime now) {
        finishParticipation(order, operator, "VOID", reason, now);
        deadlines.cancelAll(order.getRepairNo());
        order.voidOrder(reason, operator, now);
        order.transition(RepairOrderStatus.VOIDED, null, now);
    }

    private void finishParticipation(RepairOrder order, Long operator, String action,
                                     String reason, LocalDateTime now) {
        List<RepairAssignment> history = assignments.history(order);
        history.stream().filter(item -> item.getEndedAt() == null)
                .forEach(item -> assignments.end(item, now, action));
        for (RepairException problem : problems.history(order)) {
            if (problem.isOpen()) {
                problems.resolve(problem, action, reason, operator, now, true);
            }
        }
        notifications.closeTodos(TodoType.REPAIR_COORDINATE, order.getRepairNo(), TodoStatus.INVALID);
        notifications.closeTodos(TodoType.REPAIR_HELPER_APPROVAL, order.getRepairNo(), TodoStatus.INVALID);
    }
}
