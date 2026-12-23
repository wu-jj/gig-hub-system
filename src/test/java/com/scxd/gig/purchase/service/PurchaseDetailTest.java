package com.scxd.gig.purchase.service;

import com.scxd.gig.attachment.entity.Attachment;
import com.scxd.gig.attachment.enums.AttachmentBizType;
import com.scxd.gig.attachment.enums.AttachmentStage;
import com.scxd.gig.attachment.repository.AttachmentRepository;
import com.scxd.gig.audit.service.AuditService;
import com.scxd.gig.exception.ForbiddenException;
import com.scxd.gig.purchase.command.PurchaseDetailCommand;
import com.scxd.gig.purchase.entity.PurchaseOrder;
import com.scxd.gig.purchase.enums.PurchaseApprovalResult;
import com.scxd.gig.purchase.repository.PurchaseItemRepository;
import com.scxd.gig.purchase.repository.PurchaseOrderRepository;
import com.scxd.gig.repair.entity.RepairOrder;
import com.scxd.gig.repair.enums.RepairOrderStatus;
import com.scxd.gig.repair.repository.RepairOrderRepository;
import com.scxd.gig.security.authorization.BizRole;
import com.scxd.gig.security.authorization.CurrentOperatorService;
import com.scxd.gig.security.authorization.OperatorContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PurchaseDetailTest {
    @Mock private PurchaseOrderRepository purchases;
    @Mock private PurchaseItemRepository items;
    @Mock private RepairOrderRepository repairs;
    @Mock private CurrentOperatorService current;
    @Mock private AttachmentRepository attachments;
    @Mock private AuditService audit;
    @Mock private RepairOrder repair;
    @InjectMocks private PurchaseOrderService service;

    private final LocalDateTime now = LocalDateTime.of(2026, 12, 11, 9, 0);
    private final PurchaseOrder order = PurchaseOrder.submitted("P1", "G1", 1, null, "R1", 1L, 2L, 3L, "维修员", now);

    private void setupDetail() {
        when(purchases.findByPurchaseNo("P1")).thenReturn(Optional.of(order));
        when(purchases.findByGroupNoOrderByVersionAsc("G1")).thenReturn(List.of(order));
        when(repairs.findByRepairNo("R1")).thenReturn(Optional.of(repair));
        when(repair.getStatus()).thenReturn(RepairOrderStatus.PURCHASING);
    }

    private OperatorContext operator(BizRole role, long workshop, Long... permissions) {
        return new OperatorContext(4L, "manager", "04", "经办人", 1L, workshop,
                Set.of(role), "WEB", Set.of(permissions));
    }

    private List<String> actions(OperatorContext actor) {
        when(current.current()).thenReturn(actor);
        return service.detail(new PurchaseDetailCommand("P1")).managementActions();
    }

    @Test
    @DisplayName("管理员只读，主任或主管须有本车间审批权，批准后仅主管能开始采购")
    void roleAndScope() {
        setupDetail();
        var director = operator(BizRole.WORKSHOP_DIRECTOR, 2, 100302L, 100303L);
        var supervisor = operator(BizRole.REPAIR_SUPERVISOR, 2, 100302L, 100303L);
        assertThat(actions(operator(BizRole.ADMIN, 8, 100302L))).isEmpty();
        assertThat(actions(operator(BizRole.WORKSHOP_DIRECTOR, 2))).isEmpty();
        assertThatThrownBy(() -> actions(operator(BizRole.REPAIR_SUPERVISOR, 8, 100302L)))
                .isInstanceOf(ForbiddenException.class);
        assertThat(actions(director)).containsExactly("APPROVE");
        assertThat(actions(supervisor)).containsExactly("APPROVE");
        order.approve(PurchaseApprovalResult.APPROVED, null, 4L, "主任", now);
        assertThat(actions(director)).isEmpty();
        assertThat(actions(supervisor)).containsExactly("PROCURE");
    }

    @Test
    @DisplayName("原单终结或不存在、历史版本、缺少版本历史均只读")
    void unavailableOrHistorical() {
        setupDetail();
        var director = operator(BizRole.WORKSHOP_DIRECTOR, 2, 100302L);
        assertThat(actions(director)).containsExactly("APPROVE");
        when(repair.getStatus()).thenReturn(RepairOrderStatus.SUCCESS, RepairOrderStatus.VOIDED);
        assertThat(actions(director)).isEmpty();
        assertThat(actions(director)).isEmpty();
        when(repairs.findByRepairNo("R1")).thenReturn(Optional.empty());
        assertThat(actions(director)).isEmpty();
        when(repairs.findByRepairNo("R1")).thenReturn(Optional.of(repair));
        when(repair.getStatus()).thenReturn(RepairOrderStatus.REPAIRING);
        assertThat(actions(director)).containsExactly("APPROVE");
        var latest = PurchaseOrder.submitted("P2", "G1", 2, "P1", "R1", 1L, 2L, 3L, "维修员", now);
        when(purchases.findByGroupNoOrderByVersionAsc("G1")).thenReturn(List.of(order, latest), List.of());
        assertThat(actions(director)).isEmpty();
        assertThat(actions(director)).isEmpty();
    }

    @Test
    @DisplayName("到货登记需要当前版本到货照片，上传和登记分别检查权限")
    void arrivalEvidence() {
        setupDetail();
        order.approve(PurchaseApprovalResult.APPROVED, null, 4L, "主管", now);
        order.procure(4L, "主管", now, null);
        var supervisor = operator(BizRole.REPAIR_SUPERVISOR, 2, 100304L, 100401L);
        var other = photo(supervisor, AttachmentStage.ARRIVED, 2);
        var evidence = photo(supervisor, AttachmentStage.PURCHASE_EVIDENCE, 1);
        var arrived = photo(supervisor, AttachmentStage.ARRIVED, 1);
        when(attachments.findByBizTypeAndBizNoOrderByUploadedAtAscIdAsc(AttachmentBizType.PURCHASE, "P1"))
                .thenReturn(List.of(other, evidence), List.of(arrived));
        assertThat(actions(supervisor)).containsExactly("UPLOAD_ARRIVED");
        assertThat(actions(supervisor)).containsExactly("UPLOAD_ARRIVED", "ARRIVE");
        assertThat(actions(operator(BizRole.REPAIR_SUPERVISOR, 2, 100304L))).containsExactly("ARRIVE");
        assertThat(actions(operator(BizRole.WORKSHOP_DIRECTOR, 2, 100304L, 100401L))).isEmpty();
    }

    private Attachment photo(OperatorContext actor, AttachmentStage stage, int version) {
        return Attachment.confirmed("A1", AttachmentBizType.PURCHASE, "P1", null, null, version,
                stage, null, "photo.jpg", "image/jpeg", 12L, now, null, null, null, "OP1", actor);
    }
}
