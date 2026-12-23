package com.scxd.gig.sequence;

import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * 持久化发号服务。每次只锁一个序列，独立提交后立即释放。
 * 业务回滚允许跳号，已经分配给其他请求的编号始终不可重用。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DatabaseSequenceService {

    /**
     * 与旧服务共用同一把 Redis 计数器。一次脚本内补齐数据库下限、递增并设置有效期。
     * 使用十进制字符串比较和返回值，避免 Lua 浮点数损失大整数精度。
     */
    private static final DefaultRedisScript<String> RESERVE = new DefaultRedisScript<>("""
            local current = redis.call('GET', KEYS[1])
            local floor = ARGV[1]
            if not current or #current < #floor or (#current == #floor and current < floor) then
                if ARGV[2] == 'check' then
                    return 'missing'
                end
                redis.call('SET', KEYS[1], floor)
            end
            redis.call('INCR', KEYS[1])
            if ARGV[3] == '0' then
                redis.call('PERSIST', KEYS[1])
            else
                redis.call('EXPIRE', KEYS[1], ARGV[3])
            end
            return redis.call('GET', KEYS[1])
            """, String.class);

    private final BizSequenceRepository bizSequenceRepository;
    private final EntityManager entityManager;
    private final StringRedisTemplate redisTemplate;
    private final Set<String> offline = ConcurrentHashMap.newKeySet();

    /** 首次使用或旧版 Redis 计数丢失才核对业务表，平时只访问序列表和同名 Redis 键。 */
    @Transactional(propagation = Propagation.REQUIRES_NEW, isolation = Isolation.READ_COMMITTED)
    public long nextGlobal(GlobalSequence series, boolean initialize) {
        return nextPersistent(series.name(), initialize, () -> historicalMaximum(series), 0);
    }

    /** 调试与维修锁定同一日序列，首次发号同时核对两条业务线和旧版 Redis 计数。 */
    @Transactional(propagation = Propagation.REQUIRES_NEW, isolation = Isolation.READ_COMMITTED)
    public long nextOrder(String day, boolean initialize) {
        return nextPersistent("ORDER:" + day, initialize,
                () -> bizSequenceRepository.maximumOrderNumber("WO-" + day + "-%").longValueExact(),
                Duration.ofDays(2).toSeconds());
    }

    private long nextPersistent(String name, boolean initialize, LongSupplier maximum, long ttlSeconds) {
        bizSequenceRepository.ensureRow(name);
        BizSequence sequence = bizSequenceRepository.findForUpdate(name).orElseThrow();
        long floor = sequence.getCurrentValue();
        boolean checked = initialize || floor == 0;
        if (checked) floor = Math.max(floor, maximum.getAsLong());
        List<String> key = List.of(SequenceService.KEY_PREFIX + name);
        String result = reserve(key, floor, checked, ttlSeconds);
        if ("missing".equals(result)) {
            // 老实例可能在上次持久化后单独发过号，计数器丢失时重新核对这些已提交记录。
            floor = Math.max(floor, maximum.getAsLong());
            checked = true;
            result = reserve(key, floor, true, ttlSeconds);
        }
        if (result == null) {
            // 首次断线也核对一次旧服务在 Redis 中领先的编号，同一段故障期间不重复扫表。
            if (!checked && !offline.contains(name)) floor = Math.max(floor, maximum.getAsLong());
            offline.add(name);
        } else {
            offline.remove(name);
        }
        long next = result == null ? Math.incrementExact(floor) : Long.parseLong(result);
        if (next <= floor) {
            throw new IllegalStateException("持久序列未正确递增：" + name);
        }
        sequence.setCurrentValue(next);
        return next;
    }

    private long historicalMaximum(GlobalSequence series) {
        Object maximum = entityManager.createNativeQuery(series.maximumSql()).getSingleResult();
        return new BigDecimal(maximum.toString()).longValueExact();
    }

    private String reserve(List<String> key, long floor, boolean checked, long ttlSeconds) {
        try {
            return redisTemplate.execute(RESERVE, key, Long.toString(floor), checked ? "reserve" : "check",
                    Long.toString(ttlSeconds));
        } catch (RuntimeException ex) {
            log.warn("Redis 不可用，改用持久序列，key={}，原因={}", key.get(0), ex.getClass().getSimpleName());
            return null;
        }
    }

    /** 仅用于采购版本的原有兜底逻辑。 */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public long next(String name) {
        BizSequence sequence = bizSequenceRepository.findForUpdate(name).orElseGet(() -> {
            BizSequence created = new BizSequence();
            created.setSeqName(name);
            created.setCurrentValue(0L);
            return bizSequenceRepository.save(created);
        });
        long next = sequence.getCurrentValue() + 1;
        sequence.setCurrentValue(next);
        bizSequenceRepository.save(sequence);
        return next;
    }
}
