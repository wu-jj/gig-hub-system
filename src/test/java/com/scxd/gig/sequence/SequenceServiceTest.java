package com.scxd.gig.sequence;

import com.scxd.gig.util.TimeUtil;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.RedisScript;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

/** 用原生单元测试核对历史对齐、断连回退和按日编号兼容性。 */
class SequenceServiceTest {

    private final BizSequenceRepository repository = mock(BizSequenceRepository.class);
    private final EntityManager entityManager = mock(EntityManager.class);
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final DatabaseSequenceService database = new DatabaseSequenceService(repository, entityManager, redis);
    private final SequenceService service = new SequenceService(redis, database);
    private final Query maximum = mock(Query.class);

    @Test
    @DisplayName("旧实例独立发号后 Redis 断开，断线首笔重新核对一次，持续断线不再扫描")
    void legacyInstanceIssuedBeforeOutage() {
        prepare(GlobalSequence.TODO, 40, 40);
        when(maximum.getSingleResult()).thenReturn(40L, 50L);
        when(reserve("TODO", 40, "reserve")).thenReturn("41");
        assertThat(service.nextTodoNo()).isEqualTo("TD-000041");
        assertThat(service.nextTodoNo()).isEqualTo("TD-000051");
        assertThat(service.nextTodoNo()).isEqualTo("TD-000052");
        verify(maximum, times(2)).getSingleResult();
    }

    @Test
    @DisplayName("首次对照已有最大号，旧服务计数更大时以旧计数为准，第二次不再扫描")
    void alignOnce() {
        BizSequence row = prepare(GlobalSequence.OPERATION, 20, 500);
        when(reserve("OPERATION", 500, "reserve")).thenReturn("721");
        when(reserve("OPERATION", 721, "check")).thenReturn("722");
        assertThat(service.nextOperationNo()).isEqualTo("OP-000721");
        assertThat(service.nextOperationNo()).isEqualTo("OP-000722");
        assertThat(row.getCurrentValue()).isEqualTo(722);
        verify(entityManager, times(1)).createNativeQuery(anyString());
        verify(redis, never()).expire(anyString(), any(Duration.class));
    }

    @Test
    @DisplayName("计数器丢失后重新对照旧服务新写入的号码，六位以上不截断")
    void redisEvicted() {
        BizSequence row = prepare(GlobalSequence.MESSAGE, 4, 2);
        when(maximum.getSingleResult()).thenReturn(2L, 1_000_000L);
        when(reserve("MESSAGE", 4, "reserve")).thenReturn("5");
        when(reserve("MESSAGE", 5, "check")).thenReturn("missing");
        when(reserve("MESSAGE", 1_000_000, "reserve")).thenReturn("1000001");
        assertThat(service.nextMessageNo()).isEqualTo("MSG-000005");
        assertThat(service.nextMessageNo()).isEqualTo("MSG-1000001");
        assertThat(row.getCurrentValue()).isEqualTo(1_000_001);
        verify(maximum, times(2)).getSingleResult();
    }

    @Test
    @DisplayName("Redis 中断后按持久值继续，恢复时以上次持久值为下限")
    void outage() {
        BizSequence row = prepare(GlobalSequence.TODO, 321, 200);
        when(reserve("TODO", 321, "reserve")).thenThrow(new IllegalStateException("连接失败"));
        assertThat(service.nextTodoNo()).isEqualTo("TD-000322");
        assertThat(row.getCurrentValue()).isEqualTo(322);
        when(reserve("TODO", 322, "check")).thenReturn("323");
        assertThat(service.nextTodoNo()).isEqualTo("TD-000323");
        assertThat(row.getCurrentValue()).isEqualTo(323);
    }

    @Test
    @DisplayName("初始化失败后下次仍须核对历史，不能把失败标记为已完成")
    void retryBootstrap() {
        prepare(GlobalSequence.ATTACHMENT, 0, 0);
        when(maximum.getSingleResult()).thenThrow(new IllegalStateException("查历史失败")).thenReturn(80L);
        assertThatThrownBy(service::nextAttachmentNo).isInstanceOf(IllegalStateException.class);
        assertThat(service.nextAttachmentNo()).isEqualTo("AT-000081");
        verify(maximum, times(2)).getSingleResult();
    }

    @Test
    @DisplayName("采购组号与反馈号各自独立，操作流水另核对附件直接分配的编号")
    void otherGlobalSeries() {
        prepare(GlobalSequence.PURCHASE_GROUP, 0, 5);
        assertThat(service.nextGroupNo()).isEqualTo("PG-000006");
        prepare(GlobalSequence.FEEDBACK, 0, 7);
        assertThat(service.nextFeedbackNo()).isEqualTo("FB-000008");
        assertThat(GlobalSequence.OPERATION.maximumSql()).contains("FROM biz_event", "FROM attachment");
        assertThat(GlobalSequence.MESSAGE.maximumSql()).contains("SUBSTRING(message_no, 5)");
    }

    @Test
    @DisplayName("调试和维修按日共用持久序列，两次分配均先锁同一行，正常时只核对一次历史")
    void dailyOrderSequence() {
        String date = TimeUtil.todayText();
        String name = "ORDER:" + date;
        BizSequence row = prepareOrder(date, 0, 0);
        when(reserve(name, 0, "reserve")).thenReturn("1");
        when(reserve(name, 1, "check")).thenReturn("2");
        assertThat(service.nextOrderNo()).isEqualTo("WO-" + date + "-001");
        assertThat(service.nextOrderNo()).isEqualTo("WO-" + date + "-002");
        assertThat(row.getCurrentValue()).isEqualTo(2L);
        var calls = inOrder(repository);
        calls.verify(repository).ensureRow(name);
        calls.verify(repository).findForUpdate(name);
        calls.verify(repository).maximumOrderNumber("WO-" + date + "-%");
        calls.verify(repository).ensureRow(name);
        calls.verify(repository).findForUpdate(name);
        calls.verifyNoMoreInteractions();
    }

    @Test
    @DisplayName("历史重号当天从两条线的最大号续发，Redis 清空后仍高于已发号码，超过三位不截断")
    void historicalOrdersAndLostRedis() {
        String date = TimeUtil.todayText();
        String name = "ORDER:" + date;
        BizSequence row = prepareOrder(date, 3, 9);
        when(reserve(name, 9, "reserve")).thenReturn("10");
        assertThat(service.nextOrderNo()).isEqualTo("WO-" + date + "-010");
        when(reserve(name, 10, "check")).thenReturn("missing");
        when(repository.maximumOrderNumber("WO-" + date + "-%")).thenReturn(BigDecimal.valueOf(999));
        when(reserve(name, 999, "reserve")).thenReturn("1000");
        assertThat(service.nextOrderNo()).isEqualTo("WO-" + date + "-1000");
        assertThat(row.getCurrentValue()).isEqualTo(1000L);
    }

    @Test
    @DisplayName("两个实例交替发号，旧 Redis 计数领先、断连和恢复均以最后一次持久值为下限")
    void sharedOrderSequenceDuringOutage() {
        String date = TimeUtil.todayText();
        String name = "ORDER:" + date;
        BizSequence row = prepareOrder(date, 1, 3);
        SequenceService another = new SequenceService(redis, new DatabaseSequenceService(repository, entityManager, redis));
        when(reserve(name, 3, "reserve")).thenReturn("9");
        when(reserve(name, 9, "reserve")).thenThrow(new IllegalStateException("连接失败"));
        when(reserve(name, 10, "check")).thenReturn("missing");
        when(reserve(name, 10, "reserve")).thenReturn("11");
        assertThat(service.nextOrderNo()).isEqualTo("WO-" + date + "-009");
        assertThat(another.nextOrderNo()).isEqualTo("WO-" + date + "-010");
        assertThat(service.nextOrderNo()).isEqualTo("WO-" + date + "-011");
        assertThat(row.getCurrentValue()).isEqualTo(11L);
    }

    @Test
    @DisplayName("采购按日独立编号，旧键过期规则不变")
    void purchaseSequenceUnchanged() {
        @SuppressWarnings("unchecked")
        ValueOperations<String, String> values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        String date = TimeUtil.todayText();
        String purchase = "gig:seq:PURCHASE:" + date;
        when(values.increment(purchase)).thenReturn(1L);
        assertThat(service.nextPurchaseNo()).isEqualTo("PR-" + date + "-001");
        verify(redis).expire(purchase, Duration.ofDays(2));
        verifyNoInteractions(repository, entityManager);
    }

    private BizSequence prepareOrder(String day, long currentValue, long historicalValue) {
        BizSequence row = new BizSequence();
        row.setSeqName("ORDER:" + day);
        row.setCurrentValue(currentValue);
        when(repository.findForUpdate(row.getSeqName())).thenReturn(Optional.of(row));
        when(repository.maximumOrderNumber("WO-" + day + "-%")).thenReturn(BigDecimal.valueOf(historicalValue));
        return row;
    }

    private BizSequence prepare(GlobalSequence type, long currentValue, long historicalValue) {
        BizSequence row = new BizSequence();
        row.setSeqName(type.name());
        row.setCurrentValue(currentValue);
        when(repository.findForUpdate(type.name())).thenReturn(Optional.of(row));
        when(entityManager.createNativeQuery(type.maximumSql())).thenReturn(maximum);
        when(maximum.getSingleResult()).thenReturn(historicalValue);
        return row;
    }

    private String reserve(String name, long floor, String mode) {
        return redis.execute(ArgumentMatchers.<RedisScript<String>>any(),
                eq(List.of("gig:seq:" + name)), eq(Long.toString(floor)), eq(mode),
                eq(name.startsWith("ORDER:") ? "172800" : "0"));
    }
}
