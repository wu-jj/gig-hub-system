package com.scxd.gig.sequence;

import com.scxd.gig.util.TimeUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 单号生成器。
 * 工单与采购版本按日自增，其他编号使用数据库持久化的全局序列。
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

    static final String KEY_PREFIX = "gig:seq:";

    private final StringRedisTemplate redisTemplate;
    private final DatabaseSequenceService databaseSequenceService;
    /** 仅在独立发号事务成功提交后记为已核对，失败会在下次使用时重新校准。 */
    private final Set<GlobalSequence> initialized = ConcurrentHashMap.newKeySet();
    private volatile String initializedOrderDay;

    public String nextOrderNo() {
        String day = TimeUtil.todayText();
        long number = databaseSequenceService.nextOrder(day, !day.equals(initializedOrderDay));
        initializedOrderDay = day;
        return String.format(Locale.ROOT, "WO-%s-%03d", day, number);
    }

    public String nextPurchaseNo() {
        String day = TimeUtil.todayText();
        return String.format("PR-%s-%03d", day, nextDaily("PURCHASE:" + day));
    }

    public String nextGroupNo() {
        return global(GlobalSequence.PURCHASE_GROUP);
    }

    public String nextOperationNo() {
        return global(GlobalSequence.OPERATION);
    }

    public String nextAttachmentNo() {
        return global(GlobalSequence.ATTACHMENT);
    }

    public String nextFeedbackNo() {
        return global(GlobalSequence.FEEDBACK);
    }

    public String nextMessageNo() {
        return global(GlobalSequence.MESSAGE);
    }

    public String nextTodoNo() {
        return global(GlobalSequence.TODO);
    }

    private String global(GlobalSequence sequence) {
        long number = databaseSequenceService.nextGlobal(sequence, !initialized.contains(sequence));
        initialized.add(sequence);
        return sequence.format(number);
    }

    private long nextDaily(String name) {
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
