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
    @DisplayName("调试维修共用每日工单号，采购按日独立编号，旧键过期规则不变")
    void dailySequencesUnchanged() {
        @SuppressWarnings("unchecked")
        ValueOperations<String, String> values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        String date = TimeUtil.todayText();
        String order = "gig:seq:ORDER:" + date;
        String purchase = "gig:seq:PURCHASE:" + date;
        when(values.increment(order)).thenReturn(1L, 2L);
        when(values.increment(purchase)).thenReturn(1L);
        assertThat(service.nextOrderNo()).isEqualTo("WO-" + date + "-001");
        assertThat(service.nextOrderNo()).isEqualTo("WO-" + date + "-002");
        assertThat(service.nextPurchaseNo()).isEqualTo("PR-" + date + "-001");
        verify(redis).expire(order, Duration.ofDays(2));
        verify(redis).expire(purchase, Duration.ofDays(2));
        verifyNoInteractions(repository, entityManager);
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
                eq(List.of("gig:seq:" + name)), eq(Long.toString(floor)), eq(mode));
    }
}
