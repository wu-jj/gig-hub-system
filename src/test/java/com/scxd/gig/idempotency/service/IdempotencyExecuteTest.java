package com.scxd.gig.idempotency.service;

import com.scxd.gig.exception.ServiceException;
import com.scxd.gig.idempotency.entity.BizRequest;
import com.scxd.gig.idempotency.repository.BizRequestRepository;
import com.scxd.gig.purchase.dto.PurchaseActionResult;
import com.scxd.gig.security.authorization.CurrentOperatorService;
import com.scxd.gig.security.authorization.OperatorContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** 普通写入口须在业务动作前登记原始请求键，只有首次操作人能读到成功结果。 */
class IdempotencyExecuteTest {

    private static final String ACTION = "PURCHASE_APPLY";
    private static final String REQUEST = "request-01";
    private final BizRequestRepository requests = mock(BizRequestRepository.class);
    private final CurrentOperatorService current = mock(CurrentOperatorService.class);
    private final IdempotencyService service = new IdempotencyService(requests, current);
    private final PurchaseActionResult result = new PurchaseActionResult(
            "P-1", "G-1", 1, "R-1", "SUBMITTED", 1, "PURCHASING", "OP-1",
            LocalDateTime.of(2026, 12, 12, 10, 30));

    @Test
    @DisplayName("普通入口先按去空格后的原键登记，弱网连点只执行业务一次并回放首次快照")
    void reservesBeforeActionAndReplaysFirstResult() {
        when(current.current()).thenReturn(operator(7L));
        BizRequest record = BizRequest.of(REQUEST, ACTION, 7L, null);
        when(requests.findReserved(REQUEST, ACTION)).thenReturn(Optional.of(record));
        Runnable write = mock(Runnable.class);
        Supplier<PurchaseActionResult> action = () -> {
            write.run();
            return result;
        };

        assertThat(service.execute("  " + REQUEST + " ", ACTION, PurchaseActionResult.class, action)).isSameAs(result);
        assertThat(record.getBusinessNo()).isEqualTo(result.purchaseNo());
        assertThat(service.execute(REQUEST, ACTION, PurchaseActionResult.class, action)).isEqualTo(result).isNotSameAs(result);

        var order = inOrder(requests, write);
        order.verify(requests).reserve(eq(REQUEST), eq(ACTION), eq(7L), any(LocalDateTime.class));
        order.verify(requests).findReserved(REQUEST, ACTION);
        order.verify(write).run();
        order.verify(requests).reserve(eq(REQUEST), eq(ACTION), eq(7L), any(LocalDateTime.class));
        order.verify(requests).findReserved(REQUEST, ACTION);
        order.verifyNoMoreInteractions();
    }

    @Test
    @DisplayName("切换账号后重用相同请求键，既不读他人历史结果也不再次执行业务")
    void rejectsAnotherOperatorBeforeReplay() {
        BizRequest legacy = BizRequest.of(REQUEST, ACTION, 7L, result);
        when(requests.findReserved(REQUEST, ACTION)).thenReturn(Optional.of(legacy));
        when(current.current()).thenReturn(operator(7L), operator(8L));
        Runnable write = mock(Runnable.class);
        Supplier<PurchaseActionResult> action = () -> {
            write.run();
            return result;
        };

        assertThat(service.execute(REQUEST, ACTION, PurchaseActionResult.class, action)).isEqualTo(result);
        assertThatThrownBy(() -> service.execute(REQUEST, ACTION, PurchaseActionResult.class, action))
                .isInstanceOf(ServiceException.class).hasMessageContaining("请求标识已被使用");
        verifyNoInteractions(write);
    }

    @Test
    @DisplayName("登记异常直接向事务传播，业务不得提前执行或返回本地成功结果")
    void propagatesRegistrationFailure() {
        when(current.current()).thenReturn(operator(7L));
        var failure = new DataIntegrityViolationException("登记失败");
        doThrow(failure).when(requests)
                .reserve(eq(REQUEST), eq(ACTION), eq(7L), any(LocalDateTime.class));
        Runnable write = mock(Runnable.class);

        assertThatThrownBy(() -> service.execute(REQUEST, ACTION, PurchaseActionResult.class, () -> {
            write.run();
            return result;
        })).isSameAs(failure);
        verifyNoInteractions(write);
    }

    @Test
    @DisplayName("请求标识和动作标识仍在登记前校验")
    void rejectsBlankKeysBeforeReservation() {
        assertThatThrownBy(() -> service.execute(" ", ACTION, PurchaseActionResult.class, () -> result))
                .isInstanceOf(ServiceException.class).hasMessageContaining("requestId");
        assertThatThrownBy(() -> service.execute(REQUEST, " ", PurchaseActionResult.class, () -> result))
                .isInstanceOf(ServiceException.class).hasMessageContaining("动作标识");
        verifyNoInteractions(current, requests);
    }

    private OperatorContext operator(Long id) {
        return new OperatorContext(id, "operator", "E" + id, "操作员", 1L, 2L, Set.of(), "APP", Set.of());
    }
}
