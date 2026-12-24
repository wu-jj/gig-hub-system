package com.scxd.gig.repair.service;

import com.scxd.gig.exception.BusinessConflictException;
import com.scxd.gig.exception.ForbiddenException;
import com.scxd.gig.purchase.access.PurchaseRepairGuard;
import com.scxd.gig.purchase.entity.PurchaseOrder;
import com.scxd.gig.purchase.enums.PurchaseOrderStatus;
import com.scxd.gig.purchase.repository.PurchaseOrderRepository;
import com.scxd.gig.repair.access.RepairWorkflowAccess;
import com.scxd.gig.repair.entity.RepairAssignment;
import com.scxd.gig.repair.entity.RepairException;
import com.scxd.gig.repair.entity.RepairOrder;
import com.scxd.gig.repair.enums.RepairOrderStatus;
import com.scxd.gig.security.authentication.user.domain.UserInfo;
import com.scxd.gig.security.authorization.BizRole;
import com.scxd.gig.security.authentication.role.domain.RoleInfo;
import com.scxd.gig.security.authorization.OperatorContext;
import com.scxd.gig.workflow.service.RosterService;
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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** 现场按钮、主单经办范围、协作审批与独立升级的权限边界。 */
@ExtendWith(MockitoExtension.class)
class RepairWorkflowAccessTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 12, 8, 0);
    private static final OperatorContext WORKER = operator(3L, 2L, BizRole.REPAIRER, 100202L, 100203L, 100210L);
    private static final OperatorContext DIRECTOR = operator(4L, 2L, BizRole.WORKSHOP_DIRECTOR, 100204L, 100211L, 100212L);
    private static final OperatorContext MANAGER = operator(5L, null, BizRole.PRODUCTION_MANAGER,
            100204L, 100211L, 100212L, 100213L, 100215L);
    @Mock private RosterService roster;
    @Mock private UserInfo employee;
    @InjectMocks private RepairWorkflowAccess access;
    private final RepairOrder order = RepairLifecycleTest.order();
    private final RepairAssignment main = RepairLifecycleTest.main(order);

    private static OperatorContext operator(Long id, Long workshopId, BizRole role, Long... permissions) {
        return new OperatorContext(id, role.name(), null, role.getRoleName(), 1L, workshopId,
                Set.of(role), "APP", Set.of(permissions));
    }

    @Test
    @DisplayName("接单前可拒接，接单后未到岗和返工时只允许交接，不再允许拒接")
    void handoverReplacesDeclineAfterAcceptance() {
        assertThat(actions(WORKER)).contains("DECLINE").doesNotContain("HANDOVER");
        main.accept(NOW);
        order.transition(RepairOrderStatus.ACCEPTED, 3L, NOW);
        assertThat(actions(WORKER)).contains("HANDOVER").doesNotContain("DECLINE");
        order.transition(RepairOrderStatus.REWORKING, 3L, NOW);
        assertThat(actions(WORKER)).contains("HANDOVER").doesNotContain("DECLINE");
    }

    @Test
    @DisplayName("拒接已结束本人批次，不能再次点击交接；协助待协调时仍可发起交接")
    void declineReleasesButAssistanceRetainsWorker() {
        order.transition(RepairOrderStatus.WAIT_COORDINATION, 4L, NOW);
        assertThat(actions(WORKER)).containsExactly("HANDOVER");
        main.decline(NOW);
        assertThat(actions(WORKER)).isEmpty();
        when(roster.manages(DIRECTOR, 2L)).thenReturn(true);
        assertThat(actions(DIRECTOR)).contains("REASSIGN", "RESUME", "ADD_HELPER");
    }

    @Test
    @DisplayName("未处置采购只阻止作废，升级经办人仍可验收，实际作废仍受相同采购状态约束")
    void openPurchaseOnlyBlocksVoid() {
        OperatorContext manager = operator(5L, null, BizRole.PRODUCTION_MANAGER, 100204L, 100205L);
        when(roster.manages(manager, 2L)).thenReturn(true);
        order.transition(RepairOrderStatus.WAIT_CONFIRM, 4L, NOW);
        order.escalate(5L);
        PurchaseOrderRepository purchases = mock(PurchaseOrderRepository.class);
        PurchaseRepairGuard guard = new PurchaseRepairGuard(purchases);
        List<PurchaseOrderStatus> open = List.of(PurchaseOrderStatus.PENDING_APPROVAL,
                PurchaseOrderStatus.APPROVED, PurchaseOrderStatus.PROCURING, PurchaseOrderStatus.ARRIVED);
        PurchaseOrder purchase = mock(PurchaseOrder.class);
        when(purchase.getPurchaseNo()).thenReturn("PO-1");
        when(purchases.findByRepairNoAndStatusInOrderBySubmittedAtAscIdAsc(order.getRepairNo(), open))
                .thenReturn(List.of(purchase));
        var detail = access.detailActions(order, actions(manager), guard);
        assertThat(detail.availableActions()).containsExactly("CONFIRM");
        assertThat(detail.voidBlockedByPurchase()).isTrue();
        verify(purchases).findByRepairNoAndStatusInOrderBySubmittedAtAscIdAsc(order.getRepairNo(), open);
        assertThatThrownBy(() -> guard.requireNoOpenPurchase(order.getRepairNo()))
                .isInstanceOf(BusinessConflictException.class).hasMessageContaining("PO-1");
    }

    @Test
    @DisplayName("无作废权不查询采购也不提示，采购已处置或采购模块未接入时保留作废")
    void voidCheckIsLimitedToAuthorizedDetails() {
        PurchaseOrderRepository purchases = mock(PurchaseOrderRepository.class);
        PurchaseRepairGuard guard = new PurchaseRepairGuard(purchases);
        var readOnly = access.detailActions(order, List.of("CONFIRM"), guard);
        assertThat(readOnly.voidBlockedByPurchase()).isFalse();
        verifyNoInteractions(purchases);
        var allowed = access.detailActions(order, List.of("VOID"), guard);
        assertThat(allowed.availableActions()).containsExactly("VOID");
        assertThat(allowed.voidBlockedByPurchase()).isFalse();
        assertThat(access.detailActions(order, List.of("VOID"), null)).isEqualTo(allowed);
    }

    @Test
    @DisplayName("领导在本人实际领到该异常前不能越级办理，升级后旧主任失去办理权")
    void escalationMovesAuthorityWithDeadline() {
        when(roster.manages(DIRECTOR, 2L)).thenReturn(true);
        when(roster.manages(MANAGER, 2L)).thenReturn(true);
        order.transition(RepairOrderStatus.WAIT_CONFIRM, 4L, NOW);
        assertThat(actions(MANAGER)).isEmpty();
        assertThat(actions(DIRECTOR)).containsExactly("CONFIRM");
        assertThatThrownBy(() -> access.requireManager(MANAGER, order, 100204L)).isInstanceOf(ForbiddenException.class);
        order.escalate(5L);
        assertThat(actions(MANAGER)).contains("CONFIRM", "TAKE_OVER");
        assertThat(actions(DIRECTOR)).isEmpty();
        assertThatThrownBy(() -> access.requireManager(DIRECTOR, order, 100204L)).isInstanceOf(ForbiddenException.class);
        order.escalate(6L);
        assertThat(actions(MANAGER)).isEmpty();
    }

    @Test
    @DisplayName("不得借同一路由绕过细项权限，超级管理员没有代记权")
    void routeDoesNotGrantBusinessAuthority() {
        OperatorContext missing = operator(4L, 2L, BizRole.WORKSHOP_DIRECTOR, 100212L);
        when(roster.manages(missing, 2L)).thenReturn(true);
        assertThat(actions(missing)).isEmpty();
        assertThat(actions(operator(1L, 2L, BizRole.ADMIN, 100211L, 100213L))).isEmpty();
    }

    @Test
    @DisplayName("协作人拒接待办只能由该事项经办人处理，和主修待办彼此独立")
    void rejectedHelperHasSeparateCoordinator() {
        RepairAssignment helper = helper(false);
        helper.decline(NOW);
        RepairException issue = RepairException.report("E1", helper, "DECLINE", 8L, NOW, 4L);
        when(roster.manages(DIRECTOR, 2L)).thenReturn(true);
        when(roster.manages(MANAGER, 2L)).thenReturn(true);
        assertThat(access.canResolveHelper(DIRECTOR, order, issue, helper)).isTrue();
        assertThat(access.canResolveHelper(MANAGER, order, issue, helper)).isFalse();
        issue.escalate(5L);
        assertThat(access.canResolveHelper(DIRECTOR, order, issue, helper)).isFalse();
        assertThat(access.canResolveHelper(MANAGER, order, issue, helper)).isTrue();
        issue.resolve("RESOLVE_HELPER", "另有抢修任务", "已经补派", 5L, NOW.plusHours(1), false);
        assertThat(access.canResolveHelper(MANAGER, order, issue, helper)).isFalse();
        assertThat(order.getCurrentHandlerId()).isNull();
    }

    @Test
    @DisplayName("跨车间协作由被借调方审批，申请方和其他经理不能冒领待办")
    void crossWorkshopApprovalRestrictsBothApplicantAndWorkArea() {
        OperatorContext other = operator(7L, 9L, BizRole.WORKSHOP_DIRECTOR, 100212L);
        RepairAssignment helper = helper(true);
        RepairException issue = RepairException.report("E1", helper, "HELPER_APPROVAL", 4L, NOW, 7L);
        when(employee.getFactoryId()).thenReturn(1L);
        when(employee.getWorkshopId()).thenReturn(9L);
        RoleInfo repairer = new RoleInfo();
        repairer.setRoleId(BizRole.REPAIRER.getRoleId());
        when(employee.isEnabled()).thenReturn(true);
        when(employee.getRoles()).thenReturn(Set.of(repairer));
        when(employee.getAuthorityCodes(Set.of(repairer))).thenReturn(List.of(100210L));
        when(roster.manages(other, 9L)).thenReturn(true);
        assertThat(access.canApprove(DIRECTOR, order, issue, helper, employee)).isFalse();
        assertThat(access.canApprove(MANAGER, order, issue, helper, employee)).isFalse();
        assertThat(access.canApprove(other, order, issue, helper, employee)).isTrue();
        when(employee.isEnabled()).thenReturn(false);
        assertThat(access.canApprove(other, order, issue, helper, employee)).isFalse();
        helper.approve(NOW.plusMinutes(8), 9L);
        assertThat(access.canApprove(other, order, issue, helper, employee)).isFalse();
    }

    @Test
    @DisplayName("报工必须先开工并齐备两类照片，原主修交接后失去操作权")
    void oldWorkerAndMissingPhotosCannotReport() {
        main.accept(NOW);
        order.accept(NOW);
        assertThat(actions(WORKER)).contains("START").doesNotContain("REQUEST_CONFIRM");
        main.start(NOW, false);
        order.transition(RepairOrderStatus.REPAIRING, null, NOW);
        assertThat(actions(WORKER)).contains("REQUEST_CONFIRM");
        assertThat(access.actions(WORKER, order, List.of(main), false, false, false))
                .doesNotContain("REQUEST_CONFIRM");
        main.end(NOW, "HANDOVER");
        order.release();
        assertThat(actions(WORKER)).isEmpty();
    }

    @Test
    @DisplayName("误验收只能由具备权限和车间范围的上级追加纠错轮")
    void onlyManagedSuperiorCanCorrectSuccess() {
        when(roster.manages(MANAGER, 2L)).thenReturn(true);
        order.confirmSuccess(NOW);
        assertThat(actions(DIRECTOR)).isEmpty();
        assertThat(actions(MANAGER)).containsExactly("CORRECT");
        order.startCorrection(2, RepairOrderStatus.WAIT_ACCEPT);
        assertThat(order.getDoneAt()).isNull();
        assertThat(order.getCorrectionCount()).isOne();
        assertThat(order.getReworkCount()).isZero();
        assertThat(actions(MANAGER)).isEmpty();
    }

    private RepairAssignment helper(boolean approval) {
        RepairAssignment item = RepairAssignment.dispatch(order, 2, 8L, true, null, 4L, NOW, approval);
        ReflectionTestUtils.setField(item, "id", 11L);
        return item;
    }

    private List<String> actions(OperatorContext operator) {
        return access.actions(operator, order, List.of(main), false, false, true);
    }
}
