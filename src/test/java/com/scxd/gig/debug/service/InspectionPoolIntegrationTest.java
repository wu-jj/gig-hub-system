package com.scxd.gig.debug.service;

import com.scxd.gig.application.request.Request;
import com.scxd.gig.attachment.repository.AttachmentRepository;
import com.scxd.gig.audit.entity.BizEvent;
import com.scxd.gig.audit.service.AuditService;
import com.scxd.gig.catalog.repository.ProcessInfoRepository;
import com.scxd.gig.catalog.repository.ProductProcessRepository;
import com.scxd.gig.catalog.repository.ProductRepository;
import com.scxd.gig.debug.command.DebugClaimCommand;
import com.scxd.gig.debug.command.DebugDetailCommand;
import com.scxd.gig.debug.command.DebugInspectCommand;
import com.scxd.gig.debug.command.query.InspectionPoolCommand;
import com.scxd.gig.debug.dto.InspectionPoolDTO;
import com.scxd.gig.debug.entity.DebugFeedback;
import com.scxd.gig.debug.entity.DebugOrder;
import com.scxd.gig.debug.entity.DebugRound;
import com.scxd.gig.debug.enums.InspectionResult;
import com.scxd.gig.debug.enums.RoundReasonType;
import com.scxd.gig.debug.repository.DebugFeedbackRepository;
import com.scxd.gig.debug.repository.DebugOrderRepository;
import com.scxd.gig.debug.repository.DebugRoundRepository;
import com.scxd.gig.exception.BusinessConflictException;
import com.scxd.gig.exception.ForbiddenException;
import com.scxd.gig.idempotency.repository.BizRequestRepository;
import com.scxd.gig.idempotency.service.IdempotencyService;
import com.scxd.gig.notification.service.NotificationService;
import com.scxd.gig.organization.repository.MachineRepository;
import com.scxd.gig.security.authentication.user.infrastructure.UserRepository;
import com.scxd.gig.security.authorization.BizRole;
import com.scxd.gig.security.authorization.CurrentOperatorService;
import com.scxd.gig.security.authorization.OperatorContext;
import com.scxd.gig.sequence.SequenceService;
import com.scxd.gig.support.InMemoryJpaTestConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static com.scxd.gig.security.authorization.BizRole.INSPECTOR;
import static com.scxd.gig.security.authorization.BizRole.WORKSHOP_DIRECTOR;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

/**
 * 使用内存数据库、真实事务、幂等登记和仓储复测待检池。两台设备各用一个线程和请求标识，
 * 最后从独立事务核对领取人、可见范围和判定结果。
 */
@SpringJUnitConfig({InMemoryJpaTestConfig.class, DebugOrderService.class, IdempotencyService.class})
@MockitoBean(types = {MachineRepository.class, ProductRepository.class, ProcessInfoRepository.class,
        ProductProcessRepository.class, UserRepository.class, AttachmentRepository.class, SequenceService.class})
@Sql(statements = "create unique index if not exists uk_request on biz_request(request_id, action)")
class InspectionPoolIntegrationTest {
    private static final LocalDateTime SUBMITTED = LocalDateTime.of(2026, 12, 23, 23, 50);
    private final ThreadLocal<OperatorContext> actor = new ThreadLocal<>();
    @Autowired private DebugOrderService service;
    @Autowired private DebugOrderRepository orders;
    @Autowired private DebugRoundRepository rounds;
    @Autowired private DebugFeedbackRepository feedbacks;
    @Autowired private BizRequestRepository requests;
    @MockitoBean private CurrentOperatorService current;
    @MockitoBean private AuditService audit;
    @MockitoBean private NotificationService notifications;

    @BeforeEach
    void setup() {
        when(current.current()).thenAnswer(call -> actor.get());
        when(audit.record(any())).thenAnswer(call -> BizEvent.of("OP-1", call.getArgument(0), actor.get()));
    }

    @AfterEach
    void clearMemoryData() {
        actor.remove();
        requests.deleteAllInBatch();
        feedbacks.deleteAllInBatch();
        rounds.deleteAllInBatch();
        orders.deleteAllInBatch();
    }

    @Test
    @DisplayName("两名检验员同时领取同轮仅一人成功，另一人收到明确冲突且不能判定")
    void competingClaims() throws Exception {
        waiting("D1", 2L, 2, SUBMITTED, null);
        CyclicBarrier start = new CyclicBarrier(2);
        long winner;
        var pool = Executors.newFixedThreadPool(2);
        try {
            var first = pool.submit(() -> compete(10L, start));
            var second = pool.submit(() -> compete(11L, start));
            boolean firstWon = first.get(15, TimeUnit.SECONDS);
            assertThat(second.get(15, TimeUnit.SECONDS)).isNotEqualTo(firstWon);
            winner = firstWon ? 10L : 11L;
        } finally {
            pool.shutdownNow();
        }
        long loser = winner == 10L ? 11L : 10L;
        assertThat(rounds.findByOrderNoAndRoundNo("D1", 2).orElseThrow().getClaimedBy()).isEqualTo(winner);
        assertThat(requests.findByRequestIdAndAction("claim-" + loser, "DEBUG_CLAIM")).isEmpty();
        login(winner, INSPECTOR, "APP", 2L);
        assertThat(service.claim(claim(winner)).operationNo()).isEqualTo("OP-1");
        service.claim(new DebugClaimCommand("repeat", "D1", 2, 0));
        verify(audit).record(any());
        verify(notifications).openTodo(any());
        assertThat(pool("MINE", null)).extracting(InspectionPoolDTO::orderNo).containsExactly("D1");

        login(loser, INSPECTOR, "APP", 2L);
        assertThat(pool("MINE", null)).isEmpty();
        assertThat(service.detail(new DebugDetailCommand("D1")).rounds().get(0).claimedBy()).isEqualTo(winner);
        assertThatThrownBy(() -> service.inspect(judgment())).isInstanceOf(ForbiddenException.class);
        login(1L, WORKSHOP_DIRECTOR, "WEB", 2L);
        assertThat(pool("CLAIMED", null)).extracting(InspectionPoolDTO::claimedBy).containsExactly(winner);

        login(winner, INSPECTOR, "APP", 2L);
        assertThat(service.inspect(judgment()).status()).isEqualTo("QUALIFIED");
        assertThat(pool("ALL", null)).isEmpty();
    }

    @Test
    @DisplayName("主任只能查看本车间全部待检轮次，按送检日和领取状态筛选，检验员不能扩大范围")
    void poolScopeAndDates() {
        waiting("未领", 2L, 1, SUBMITTED, null);
        waiting("本人", 2L, 1, SUBMITTED.plusMinutes(1), 10L);
        waiting("他人", 2L, 2, SUBMITTED.plusMinutes(15), 11L);
        waiting("跨车间", 3L, 1, SUBMITTED, null);
        DebugRound old = DebugRound.of("他人", 1, 1, RoundReasonType.FIRST, null, null, null, "OP");
        old.submit(1, 9L, "调试员", SUBMITTED, null);
        rounds.save(old);
        DebugRound judged = waiting("已判定", 2L, 1, SUBMITTED, 10L);
        judged.inspect(InspectionResult.QUALIFIED, 10L, "检验员", SUBMITTED.plusMinutes(3), null);
        rounds.save(judged);
        login(1L, WORKSHOP_DIRECTOR, "WEB", 2L);
        assertThat(pool("ALL", null)).extracting(InspectionPoolDTO::orderNo).containsExactly("他人", "本人", "未领");
        assertThat(pool("UNCLAIMED", null)).extracting(InspectionPoolDTO::orderNo).containsExactly("未领");
        assertThat(pool("CLAIMED", SUBMITTED.toLocalDate())).extracting(InspectionPoolDTO::orderNo).containsExactly("本人");
        assertThat(pool("ALL", SUBMITTED.toLocalDate().plusDays(1))).extracting(InspectionPoolDTO::roundNo).containsExactly(2);
        login(10L, INSPECTOR, "APP", 2L);
        assertThat(pool("ALL", null)).extracting(InspectionPoolDTO::orderNo).containsExactly("本人", "未领");
        assertThat(pool("CLAIMED", null)).extracting(InspectionPoolDTO::orderNo).containsExactly("本人");
        assertThat(pool("MINE", null)).extracting(InspectionPoolDTO::orderNo).containsExactly("本人");
        assertThat(pool("UNCLAIMED", null)).extracting(InspectionPoolDTO::orderNo).containsExactly("未领");
    }

    @Test
    @DisplayName("主任和 Web 端仅可查询，不能领取或判定，检验员不能领取外车间任务")
    void readOnlyAndWorkshopBoundary() {
        waiting("D1", 2L, 2, SUBMITTED, null);
        login(1L, WORKSHOP_DIRECTOR, "WEB", 2L);
        forbidWrites();
        login(1L, WORKSHOP_DIRECTOR, "APP", 2L);
        assertThatThrownBy(() -> pool("ALL", null)).isInstanceOf(ForbiddenException.class);
        forbidWrites();
        login(10L, INSPECTOR, "WEB", 2L);
        forbidWrites();
        login(10L, INSPECTOR, "APP", 3L);
        forbidWrites();
        login(1L, WORKSHOP_DIRECTOR, "WEB", null);
        assertThatThrownBy(() -> pool("ALL", null)).isInstanceOf(ForbiddenException.class);
        verifyNoInteractions(audit, notifications);
    }

    @Test
    @DisplayName("第 1 批反馈后第 2 批首检，历史详情与待检池一致，之后重派不改写旧轮和反馈")
    void historicalDispatch() {
        waiting("D1", 2L, 1, SUBMITTED, null);
        DebugFeedback feedback = DebugFeedback.of("F1", "D1", 1, 1, "夹具", "缺夹具", 9L, "调试员",
                SUBMITTED.minusHours(2), "OP1");
        feedback.markHandled(1L, SUBMITTED.minusMinutes(2), "重新派发", 2);
        feedbacks.save(feedback);
        login(1L, WORKSHOP_DIRECTOR, "WEB", 2L);
        assertThat(pool("ALL", null)).extracting(InspectionPoolDTO::dispatchNo).containsExactly(2);
        DebugOrder order = orders.findByOrderNo("D1").orElseThrow();
        order.startRework(2);
        order.dispatch(3, 8L, "调试乙", SUBMITTED.plusHours(1));
        orders.save(order);
        DebugFeedback later = DebugFeedback.of("F2", "D1", 2, 2, "机台", "调整机台", 9L, "调试员",
                SUBMITTED.plusMinutes(10), "OP2");
        later.markHandled(1L, SUBMITTED.plusHours(1), "安排调试乙", 3);
        feedbacks.save(later);
        var detail = service.detail(new DebugDetailCommand("D1"));
        assertThat(detail.rounds().get(0).dispatchNo()).isEqualTo(2);
        assertThat(detail.feedbacks().get(0).dispatchNo()).isOne();
        assertThat(rounds.findByOrderNoAndRoundNo("D1", 1).orElseThrow().getDispatchNo()).isOne();
    }

    /** 模拟旧单，主单已经重派到第 2 批，旧轮仍存建轮时的第 1 批。 */
    private DebugRound waiting(String no, Long shop, int number, LocalDateTime submitted, Long owner) {
        DebugOrder order = DebugOrder.pendingPrep(no, 1L, shop, 3L, 4L, "A07", "机台", 5L, "型号",
                6L, "工序", null, null, null, 1L);
        order.dispatch(1, 9L, "调试员", submitted.minusDays(1));
        order.dispatch(2, 9L, "调试员", submitted.minusMinutes(2));
        if (number > 1) order.startRework(number);
        order.submitForInspect();
        orders.save(order);
        var reason = number == 1 ? RoundReasonType.FIRST : RoundReasonType.REWORK;
        DebugRound round = DebugRound.of(no, number, 1, reason, null, null, null, "OP");
        round.submit(1, 9L, "调试员", submitted, null);
        if (owner != null) round.claim(owner, "检验员", submitted.plusMinutes(1));
        return rounds.save(round);
    }

    private void login(Long id, BizRole role, String client, Long shop) {
        actor.set(new OperatorContext(id, "user" + id, "E" + id, "测试人员", 1L, shop, Set.of(role), client, Set.of()));
    }

    private boolean compete(Long id, CyclicBarrier start) throws Exception {
        login(id, INSPECTOR, "APP", 2L);
        try {
            start.await(5, TimeUnit.SECONDS);
            service.claim(claim(id));
            return true;
        } catch (BusinessConflictException ex) {
            assertThat(ex).hasMessage("该轮已被其他检验员领取");
            return false;
        } finally {
            actor.remove();
        }
    }

    private DebugClaimCommand claim(long id) {
        return new DebugClaimCommand("claim-" + id, "D1", 2, 0);
    }

    private DebugInspectCommand judgment() {
        return new DebugInspectCommand("inspect", "D1", 2, 0, "QUALIFIED", List.of(), null);
    }

    private void forbidWrites() {
        assertThatThrownBy(() -> service.claim(claim(10))).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> service.inspect(judgment())).isInstanceOf(ForbiddenException.class);
    }

    private List<InspectionPoolDTO> pool(String state, LocalDate date) {
        var query = new InspectionPoolCommand(null, null, null, null, state, date, date, null, null, null);
        return service.inspectionPool(new Request<>(query, 1, 10)).getContent();
    }
}
