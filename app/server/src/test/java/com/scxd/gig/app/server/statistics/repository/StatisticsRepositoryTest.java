package com.scxd.gig.app.server.statistics.repository;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.scxd.gig.app.server.security.AppDirectorAccess.StatisticsScope;
import com.scxd.gig.app.server.statistics.dto.StatisticsOrder;
import com.scxd.gig.app.server.statistics.dto.StatisticsQuery;
import com.scxd.gig.app.server.statistics.dto.StatisticsTotals;
import com.scxd.gig.app.server.statistics.enums.StatisticsMetric;
import com.scxd.gig.app.server.statistics.enums.StatisticsPeriod;
import com.scxd.gig.debug.entity.DebugOrder;
import jakarta.persistence.EntityManager;
import org.hibernate.engine.spi.SharedSessionContractImplementor;
import org.hibernate.type.descriptor.jdbc.TimestampJdbcType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;

import java.sql.ResultSet;
import java.time.LocalDate;
import java.util.Collections;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

/** 核对 JDBC 绑定、查询条件和可空计时映射，不依赖本机数据库。 */
class StatisticsRepositoryTest {
    private static final LocalDate DAY = LocalDate.of(2026, 12, 12);
    private final NamedParameterJdbcTemplate jdbc = mock(NamedParameterJdbcTemplate.class);
    private final EntityManager entities = mock(EntityManager.class);
    private final StatisticsRepository repository = new StatisticsRepository(entities, jdbc);

    @BeforeEach
    void mapping() {
        var session = mock(SharedSessionContractImplementor.class, RETURNS_DEEP_STUBS);
        when(entities.unwrap(SharedSessionContractImplementor.class)).thenReturn(session);
        when(session.getJdbcTimeZone()).thenReturn(null);
        when(session.getFactory().getMappingMetamodel().getEntityDescriptor(DebugOrder.class)
                .findAttributeMapping("createdTime").getSingleJdbcMapping().getJdbcType()).thenReturn(TimestampJdbcType.INSTANCE);
    }

    @Test
    @DisplayName("摘要与明细共用首次派发、人员、机台、产线、产品工序与状态约束")
    void sameDebugFilters() {
        var query = new StatisticsQuery(DAY, StatisticsPeriod.DAY, StatisticsMetric.ACTIVE, 2,
                " M-1 ", 7L, " 产品 ", "工序", null, 5L, "wait_inspect");
        repository.query(true, query, new StatisticsScope(12L, 7L), DAY, DAY.plusDays(1), 2);
        var sql = org.mockito.ArgumentCaptor.forClass(String.class);
        var params = org.mockito.ArgumentCaptor.forClass(SqlParameterSource.class);
        verify(jdbc).queryForObject(sql.capture(), params.capture(), ArgumentMatchers.<RowMapper<StatisticsTotals>>any());
        verify(jdbc).query(sql.capture(), params.capture(), ArgumentMatchers.<RowMapper<StatisticsOrder>>any());
        for (String statement : sql.getAllValues()) {
            assertThat(statement).contains("first_dispatch.dispatch_no = 1", "first_dispatch.assignee_id = :self",
                    "o.workshop_id = :workshop", "COALESCE(o.first_dispatched_at, o.created_time) >= :start",
                    "COALESCE(o.first_dispatched_at, o.created_time) < :before", "o.line_id = :line",
                    "o.machine_code = :machine", "o.product_model = :product", "o.process_name = :process",
                    "o.status = :status", "valid AND NOT finished").doesNotContain("attachment", "M-1");
        }
        assertThat(params.getAllValues().get(0)).isSameAs(params.getValue());
        assertThat(params.getValue().getValue("status")).isEqualTo("WAIT_INSPECT");
        assertThat(params.getValue().getValue("machine")).isEqualTo("M-1");
        assertThat(params.getValue().getValue("offset")).isEqualTo(30L);
        assertThat(params.getValue().getValue("self")).isEqualTo(7L);
    }

    @Test
    @DisplayName("异常工时下钻单号不按照片展开，可空工时与零分钟分别映射")
    void repairSamples() {
        var query = new StatisticsQuery(DAY, StatisticsPeriod.DAY, StatisticsMetric.ABNORMAL, 1,
                null, null, null, null, "机械", null, null);
        when(jdbc.query(startsWith("SELECT *"), any(SqlParameterSource.class), ArgumentMatchers.<RowMapper<StatisticsOrder>>any()))
                .thenAnswer(call -> {
                    String sql = call.getArgument(0);
                    assertThat(sql).contains("first_round.round_no = 1", "r.started_at <= r.finished_at",
                            "COUNT(*) = o.current_round_no", "w.started_at > w.ended_at", "o.downtime_start > o.downtime_end",
                            "o.dispatched_at <= o.done_at", "o.fault_type = :faultType", "WHERE " + StatisticsMetric.ABNORMAL.condition())
                            .doesNotContain("attachment");
                    ResultSet row = mock(ResultSet.class);
                    when(row.getString("order_no")).thenReturn("WX-01");
                    when(row.getString("anomaly")).thenReturn("维修工时");
                    when(row.getBigDecimal("response_minutes")).thenReturn(java.math.BigDecimal.ZERO);
                    when(row.getBigDecimal("repair_minutes")).thenReturn(null);
                    when(row.getBigDecimal("wait_minutes")).thenReturn(java.math.BigDecimal.TEN);
                    RowMapper<StatisticsOrder> mapper = call.getArgument(2);
                    return Collections.nCopies(31, mapper.mapRow(row, 0));
                });
        var result = repository.query(false, query, new StatisticsScope(12L, null), DAY, DAY.plusDays(1), 1);
        assertThat(result.hasMore()).isTrue();
        assertThat(result.orders()).hasSize(30);
        var timing = result.orders().get(0).timing();
        assertThat(timing.anomaly()).isEqualTo("维修工时");
        assertThat(timing.responseMinutes()).isZero();
        assertThat(timing.repairMinutes()).isNull();
        assertThat(timing.waitMinutes()).isEqualTo(10L);
    }

    @Test
    @DisplayName("摘要序列化保留原作废分列，并提供合计、按时、一次修复及待料样本")
    void summaryFields() {
        when(jdbc.queryForObject(anyString(), any(SqlParameterSource.class), ArgumentMatchers.<RowMapper<StatisticsTotals>>any()))
                .thenAnswer(call -> {
                    ResultSet row = mock(ResultSet.class);
                    when(row.getLong("pre_dispatch_voided")).thenReturn(2L);
                    when(row.getLong("voided")).thenReturn(3L);
                    when(row.getLong("on_time_base")).thenReturn(4L);
                    when(row.getLong("on_time_orders")).thenReturn(1L);
                    when(row.getLong("first_fix_orders")).thenReturn(6L);
                    when(row.getLong("wait_samples")).thenReturn(2L);
                    when(row.getBigDecimal("wait_avg")).thenReturn(java.math.BigDecimal.valueOf(18.5));
                    RowMapper<StatisticsTotals> mapper = call.getArgument(2);
                    return mapper.mapRow(row, 0);
                });
        var query = new StatisticsQuery(DAY, StatisticsPeriod.DAY, null, null,
                null, null, null, null, null, null, null);
        var summary = repository.query(false, query, new StatisticsScope(12L, 7L), DAY, DAY.plusDays(1), 1);
        var fields = new ObjectMapper().valueToTree(summary.totals());
        assertThat(fields.path("all_voided").asLong()).isEqualTo(5L);
        assertThat(fields.path("voided").asLong()).isEqualTo(3L);
        assertThat(fields.path("on_time_base").asLong()).isEqualTo(4L);
        assertThat(fields.path("on_time").asLong()).isEqualTo(1L);
        assertThat(fields.path("first_fix").asLong()).isEqualTo(6L);
        assertThat(fields.path("wait_samples").asLong()).isEqualTo(2L);
        assertThat(fields.path("wait_avg").asDouble()).isEqualTo(18.5);
    }

    @Test
    @DisplayName("已完轮次工时和已结束待料仅正分钟计入均值与下钻，响应保留零分钟，周期仅限成功单")
    void repairCardSamples() {
        for (var metric : java.util.List.of(StatisticsMetric.ON_TIME, StatisticsMetric.WAIT,
                StatisticsMetric.REPAIR_TIME, StatisticsMetric.RESPONSE, StatisticsMetric.CYCLE)) {
            var query = new StatisticsQuery(DAY, StatisticsPeriod.DAY, metric, 1,
                    null, null, null, null, null, null, null);
            var result = repository.query(false, query, new StatisticsScope(12L, 7L), DAY, DAY.plusDays(1), 1);
            assertThat(result.personnel()).isEmpty();
            assertThat(result.workshopName()).isNull();
            var sql = org.mockito.ArgumentCaptor.forClass(String.class);
            verify(jdbc).queryForObject(sql.capture(), any(SqlParameterSource.class), ArgumentMatchers.<RowMapper<StatisticsTotals>>any());
            assertThat(sql.getValue()).contains("o.done_at <= o.expected_at", "cycle_minutes IS NOT NULL,on_time",
                    "o.current_round_no = 1 AND o.rework_count = 0 AND o.correction_count = 0",
                    "o.status <> 'SUCCESS' OR (", "COUNT(*) = o.current_round_no",
                    "SUM(CASE WHEN r.started_at <= r.finished_at", "r.round_no BETWEEN 1 AND o.current_round_no",
                    "THEN TIMESTAMPDIFF(MINUTE,r.started_at,r.finished_at) END)",
                    "AVG(IF(valid AND repair_minutes > 0,repair_minutes,NULL))",
                    "COUNT(IF(valid AND repair_minutes > 0,repair_minutes,NULL))",
                    "AVG(IF(valid AND wait_minutes > 0,wait_minutes,NULL))",
                    "COUNT(IF(valid AND wait_minutes > 0,wait_minutes,NULL))",
                    "AVG(IF(valid,response_minutes,NULL))", "AVG(IF(valid AND finished,cycle_minutes,NULL))",
                    "MAX(prev.ended_at)", "prev.id < w.id", "w.ended_at >= w.started_at",
                    "FLOOR(SUM(GREATEST(0,TIMESTAMPDIFF(SECOND", "o.assignee_id = :self");
            verify(jdbc).query(contains("WHERE " + metric.condition()), any(SqlParameterSource.class),
                    ArgumentMatchers.<RowMapper<StatisticsOrder>>any());
            clearInvocations(jdbc);
        }
    }
}
