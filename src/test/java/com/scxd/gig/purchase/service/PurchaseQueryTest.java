package com.scxd.gig.purchase.service;

import com.scxd.gig.application.config.GlobalControllerAdvice;
import com.scxd.gig.application.request.Request;
import com.scxd.gig.attachment.repository.AttachmentRepository;
import com.scxd.gig.audit.service.AuditService;
import com.scxd.gig.exception.ForbiddenException;
import com.scxd.gig.idempotency.service.IdempotencyService;
import com.scxd.gig.notification.service.NotificationService;
import com.scxd.gig.purchase.command.query.PurchaseQueryCommand;
import com.scxd.gig.purchase.controller.PurchaseOrderController;
import com.scxd.gig.purchase.dto.PurchaseOrderDTO;
import com.scxd.gig.purchase.dto.PurchasePersonDTO;
import com.scxd.gig.purchase.entity.PurchaseItem;
import com.scxd.gig.purchase.entity.PurchaseOrder;
import com.scxd.gig.purchase.enums.PurchaseApprovalResult;
import com.scxd.gig.purchase.repository.PurchaseItemRepository;
import com.scxd.gig.purchase.repository.PurchaseOrderRepository;
import com.scxd.gig.repair.repository.RepairOrderRepository;
import com.scxd.gig.repair.repository.RepairRoundRepository;
import com.scxd.gig.repair.repository.RepairWaitRecordRepository;
import com.scxd.gig.security.authentication.user.infrastructure.UserRepository;
import com.scxd.gig.security.authorization.BizRole;
import com.scxd.gig.security.authorization.CurrentOperatorService;
import com.scxd.gig.security.authorization.OperatorContext;
import com.scxd.gig.sequence.SequenceService;
import com.scxd.gig.support.InMemoryJpaTestConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** 在独立内存库验证历史采购单的人员筛选、实际审批人和领用改派后的可见范围。 */
@SpringJUnitConfig({InMemoryJpaTestConfig.class, PurchaseOrderService.class})
@MockitoBean(types = {RepairOrderRepository.class, RepairRoundRepository.class, RepairWaitRecordRepository.class,
        AttachmentRepository.class, UserRepository.class, SequenceService.class, IdempotencyService.class,
        AuditService.class, NotificationService.class})
@Transactional
class PurchaseQueryTest {

    @Autowired private PurchaseOrderService service;
    @Autowired private PurchaseOrderRepository orders;
    @Autowired private PurchaseItemRepository items;
    @MockitoBean private CurrentOperatorService current;

    private final LocalDate day = LocalDate.of(2026, 12, 24);

    @BeforeEach
    void prepareHistory() {
        as(BizRole.REPAIR_SUPERVISOR, 10L, 1L);
        PurchaseOrder rejected = order("P1", "G1", 1L, 3L, 7L, PurchaseApprovalResult.REJECTED);
        PurchaseOrder approved = PurchaseOrder.submitted("P2", "G1", 2, "P1", "R1", 9L, 1L,
                3L, "维修三", day.atTime(9, 0));
        approved.approve(PurchaseApprovalResult.APPROVED, null, 8L, "主任八", day.atTime(10, 0));
        PurchaseOrder received = order("P3", "G2", 1L, 4L, 8L, PurchaseApprovalResult.APPROVED);
        received.procure(10L, "主管", day.atTime(11, 0), null);
        received.arrive(10L, "主管", day.atTime(12, 0));
        received.receive(4L, "维修四", day.atTime(13, 0));
        PurchaseOrder transferred = order("P4", "G3", 1L, 4L, 7L, PurchaseApprovalResult.APPROVED);
        transferred.transferReceiver(5L, 8L, day.atTime(11, 0));
        PurchaseOrder pending = order("P5", "G4", 1L, 3L, null, null);
        PurchaseOrder outside = order("P6", "G5", 2L, 6L, 9L, PurchaseApprovalResult.APPROVED);
        orders.saveAll(List.of(rejected, approved, received, transferred, pending, outside));
        items.save(PurchaseItem.of("P2", 1, "轴承", "6205", BigDecimal.ONE, "件", ""));
    }

    @Test
    @DisplayName("申请人和审批人可单独或组合筛选，叠加已有条件，重置恢复含已驳回和已领用的五条历史")
    void combineFiltersAndReset() {
        assertThat(numbers(3L, null, false)).containsExactlyInAnyOrder("P1", "P2", "P5");
        assertThat(numbers(null, 8L, false)).containsExactlyInAnyOrder("P2", "P3");
        assertThat(numbers(3L, 8L, false)).containsExactly("P2");
        assertThat(numbers(3L, 7L, false)).containsExactly("P1");
        assertThat(numbers(3L, 7L, true)).isEmpty();
        assertThat(numbers(null, null, true)).containsExactlyInAnyOrder("P2", "P3", "P4", "P5");
        var combined = new PurchaseQueryCommand("APPROVED", "R1", "G1", 3L, 8L, "6205", "P2", day, day, true);
        assertThat(numbers(combined)).containsExactly("P2");
        assertThat(numbers(null, null, false)).containsExactlyInAnyOrder("P1", "P2", "P3", "P4", "P5");
    }

    @Test
    @DisplayName("人员选项按全量有权历史去重，车间边界与领用改派均不能被主动传入的人员条件绕过")
    void scopeAndTransferredReceiver() {
        var people = service.queryPeople();
        assertThat(people.requesters()).extracting(PurchasePersonDTO::id).containsExactlyInAnyOrder(3L, 4L);
        assertThat(people.approvers()).extracting(PurchasePersonDTO::id).containsExactlyInAnyOrder(7L, 8L);
        assertThat(numbers(6L, 9L, false)).isEmpty();
        as(BizRole.REPAIRER, 5L, 1L);
        assertThat(numbers(4L, 7L, false)).containsExactly("P4");
        assertThat(numbers(5L, null, false)).isEmpty();
        assertThat(numbers(4L, 8L, false)).isEmpty();
        assertThat(service.queryPeople().requesters()).extracting(PurchasePersonDTO::id).containsExactly(4L);
        assertThat(service.queryPeople().approvers()).extracting(PurchasePersonDTO::id).containsExactly(7L);
        as(BizRole.ADMIN, 11L, null);
        assertThat(numbers(6L, 9L, false)).containsExactly("P6");
        assertThat(service.queryPeople().approvers()).extracting(PurchasePersonDTO::id).containsExactlyInAnyOrder(7L, 8L, 9L);
        as(BizRole.WORKSHOP_DIRECTOR, 8L, null);
        assertThatThrownBy(service::queryPeople).isInstanceOf(ForbiddenException.class);
    }

    @Test
    @DisplayName("采购查询接口按参数区分人员选项和分页查询，不影响原有列表响应")
    void peopleAndListSharePurchaseQueryPermission() throws Exception {
        var mvc = MockMvcBuilders.standaloneSetup(new PurchaseOrderController(service))
                .setControllerAdvice(new GlobalControllerAdvice()).build();
        mvc.perform(post("/purchase/query").param("options", "people"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.requesters.length()").value(2))
                .andExpect(jsonPath("$.data.approvers.length()").value(2));
        mvc.perform(post("/purchase/query").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"body":{"requesterId":3,"approverId":8},"page":1,"size":1}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].purchaseNo").value("P2"));
    }

    private void as(BizRole role, Long userId, Long workshopId) {
        when(current.current()).thenReturn(new OperatorContext(userId, "worker", null, null, 9L, workshopId,
                Set.of(role), "WEB", Set.of(100306L)));
    }

    private PurchaseOrder order(String number, String group, Long workshop, Long requester, Long approver,
                                PurchaseApprovalResult decision) {
        PurchaseOrder order = PurchaseOrder.submitted(number, group, 1, null, "R1", 9L, workshop, requester,
                "维修" + requester, day.atTime(8, 0));
        if (decision != null) {
            String reason = decision == PurchaseApprovalResult.REJECTED ? "需更正规格" : null;
            order.approve(decision, reason, approver, "审批" + approver, day.atTime(9, 0));
        }
        return order;
    }

    private List<String> numbers(Long requester, Long approver, boolean latestOnly) {
        return numbers(new PurchaseQueryCommand(null, null, null, requester, approver,
                null, null, null, null, latestOnly));
    }

    private List<String> numbers(PurchaseQueryCommand command) {
        return service.query(new Request<>(command, 1, 20)).stream().map(PurchaseOrderDTO::purchaseNo).toList();
    }
}
