package com.scxd.gig.sequence;

import com.scxd.gig.util.TimeUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * 单号生成器。
 * 单号唯一且不可变：优先使用 Redis 自增，Redis 不可用时回退到数据库行锁序列；
 * 各业务表对单号建唯一索引作为最终兜底。
 *
 * <ul>
 *     <li>工单号：WO-yyyyMMdd-NNN，调试与维修共用同一日序列</li>
 *     <li>采购版本单号：PR-yyyyMMdd-NNN；采购组号：PG-NNNNNN（重提沿用）</li>
 *     <li>操作流水：OP-NNNNNN；附件号：AT-NNNNNN；反馈号：FB-NNNNNN</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SequenceService {

    private static final String KEY_PREFIX = "gig:seq:";

    private final StringRedisTemplate redisTemplate;
    private final DatabaseSequenceService databaseSequenceService;

    public String nextOrderNo() {
        String day = TimeUtil.todayText();
        return String.format("WO-%s-%03d", day, next("ORDER:" + day));
    }

    public String nextPurchaseNo() {
        String day = TimeUtil.todayText();
        return String.format("PR-%s-%03d", day, next("PURCHASE:" + day));
    }

    public String nextGroupNo() {
        return String.format("PG-%06d", next("PURCHASE_GROUP"));
    }

    public String nextOperationNo() {
        return String.format("OP-%06d", next("OPERATION"));
    }

    public String nextAttachmentNo() {
        return String.format("AT-%06d", next("ATTACHMENT"));
    }

    public String nextFeedbackNo() {
        return String.format("FB-%06d", next("FEEDBACK"));
    }

    public String nextMessageNo() {
        return String.format("MSG-%06d", next("MESSAGE"));
    }

    public String nextTodoNo() {
        return String.format("TD-%06d", next("TODO"));
    }

    private long next(String name) {
        try {
            Long value = redisTemplate.opsForValue().increment(KEY_PREFIX + name);
            if (value != null) {
                if (value == 1L) {
                    redisTemplate.expire(KEY_PREFIX + name, Duration.ofDays(2));
                }
                return value;
            }
        } catch (Exception e) {
            log.warn("单号序列 Redis 自增失败，回退数据库序列，name={}", name, e);
        }
        return databaseSequenceService.next(name);
    }
}
