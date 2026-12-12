package com.scxd.gig.idempotency.service;

import com.scxd.gig.exception.ServiceException;
import com.scxd.gig.idempotency.IdempotentResult;
import com.scxd.gig.idempotency.entity.BizRequest;
import com.scxd.gig.idempotency.repository.BizRequestRepository;
import com.scxd.gig.security.authorization.CurrentOperatorService;
import com.scxd.gig.security.authorization.OperatorContext;
import com.scxd.gig.util.JsonUtil;
import com.scxd.gig.util.TimeUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * 写动作幂等服务。
 * 所有会新增业务数据的写动作都必须经由本服务执行，保证弱网重试、
 * 连点重复提交不会产生重复单据、重复派发或重复结论。
 *
 * <p>登记与业务动作在同一事务内：动作失败回滚时幂等记录一并回滚，
 * 客户端重试会重新执行；动作成功则记录首次结果，后续重试直接返回该结果。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class IdempotencyService {

    private final BizRequestRepository bizRequestRepository;

    private final CurrentOperatorService currentOperatorService;

    /**
     * 执行可幂等的写动作。
     *
     * @param requestId  客户端请求标识，同一动作重试时保持不变
     * @param action     动作标识，与 URI 动作一一对应
     * @param resultType 动作结果类型，必须实现 {@link IdempotentResult}
     * @param supplier   实际业务动作
     * @return 首次执行结果，或重复提交时返回的首次成功结果
     */
    @Transactional
    public <T extends IdempotentResult> T execute(String requestId, String action, Class<T> resultType, Supplier<T> supplier) {
        if (!StringUtils.hasText(requestId)) {
            throw new ServiceException("请求标识 requestId 不能为空，用于保证重复提交不产生重复数据");
        }
        if (!StringUtils.hasText(action)) {
            throw new ServiceException("动作标识不能为空");
        }
        String normalizedRequestId = requestId.trim();
        Optional<BizRequest> existing = bizRequestRepository.findByRequestIdAndAction(normalizedRequestId, action);
        if (existing.isPresent()) {
            return readResult(existing.get(), resultType);
        }
        T result = supplier.get();
        BizRequest record = BizRequest.of(normalizedRequestId, action, currentOperatorService.current().userId(), result);
        try {
            bizRequestRepository.saveAndFlush(record);
        } catch (DataIntegrityViolationException e) {
            log.warn("并发重复提交，requestId={}, action={}", normalizedRequestId, action);
            return bizRequestRepository.findByRequestIdAndAction(normalizedRequestId, action)
                    .map(recordInDb -> readResult(recordInDb, resultType))
                    .orElse(result);
        }
        return result;
    }

    /**
     * 在同一事务内先占用作用域内的请求键，再执行业务。并发重试等首个事务完成后读取原结果，
     * 首次执行失败时预约与业务一起回滚，等待者可重新执行。
     */
    @Transactional
    public <T extends IdempotentResult> T executeReserved(String requestKey, String action, OperatorContext operator,
                                                           Class<T> resultType, Supplier<T> supplier) {
        bizRequestRepository.reserve(requestKey, action, operator.userId(), TimeUtil.now());
        BizRequest record = bizRequestRepository.findReserved(requestKey, action)
                .orElseThrow(() -> new ServiceException("提交登记失败，请稍后重试"));
        if (!Objects.equals(record.getOperatorId(), operator.userId())) {
            throw new ServiceException("请求标识已被使用，请重新发起提交");
        }
        if (StringUtils.hasText(record.getResultJson())) {
            return readResult(record, resultType);
        }
        T result = supplier.get();
        record.complete(result);
        return result;
    }

    private <T> T readResult(BizRequest record, Class<T> resultType) {
        if (!StringUtils.hasText(record.getResultJson())) {
            return null;
        }
        try {
            return JsonUtil.readType(record.getResultJson(), resultType);
        } catch (Exception e) {
            log.error("幂等结果快照反序列化失败，requestId={}, action={}", record.getRequestId(), record.getAction(), e);
            throw new ServiceException("该请求已提交过，但结果快照无法解析，请查询单据确认");
        }
    }
}
