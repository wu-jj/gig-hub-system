package com.scxd.gig.app.server.workbench.repository;

import com.scxd.gig.app.server.workbench.dto.WorkbenchGroupsDTO.DateGroup;
import com.scxd.gig.app.server.workbench.repository.WorkbenchOrderRepository.Cursor;
import com.scxd.gig.app.server.workbench.repository.WorkbenchOrderRepository.Dimensions;
import com.scxd.gig.app.server.workbench.repository.WorkbenchOrderRepository.Filter;
import com.scxd.gig.app.server.workbench.repository.WorkbenchOrderRepository.PositionedOrder;
import com.scxd.gig.debug.entity.DebugOrder;
import jakarta.persistence.EntityManager;
import org.hibernate.engine.spi.SharedSessionContractImplementor;
import org.hibernate.type.descriptor.jdbc.TimestampJdbcType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.SqlTypeValue;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Calendar;
import java.util.List;
import java.util.TimeZone;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WorkbenchOrderRepositoryTimeTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 12);
    private static final LocalDateTime BEFORE_MIDNIGHT = DAY.atStartOfDay().minusSeconds(1);
    private static final LocalDateTime AFTER_MIDNIGHT = DAY.atStartOfDay().plusSeconds(1);
    private static final Filter FILTER = new Filter(27L, true, true, null);

    private final NamedParameterJdbcTemplate jdbc = mock(NamedParameterJdbcTemplate.class);
    private final EntityManager entityManager = mock(EntityManager.class);
    private final WorkbenchOrderRepository repository = new WorkbenchOrderRepository(jdbc, entityManager);

    @ParameterizedTest(name = "JDBC 存储时区 {0}，Hibernate 显式日历 {1}，午夜两侧使用业务日期")
    @CsvSource({"UTC, false", "-11:00, true", "+05:45, true"})
    void groupsOnTheBusinessDateAndBindsBusinessMidnight(String zone, boolean calendar) throws SQLException {
        ZoneId storageZone = configureTimestampMapping(zone, calendar);
        when(jdbc.query(startsWith("SELECT DISTINCT storage_day"), any(SqlParameterSource.class),
                org.mockito.ArgumentMatchers.<RowMapper<LocalDate>>any())).thenAnswer(call -> {
                    String sql = call.getArgument(0);
                    SqlParameterSource parameters = call.getArgument(1);
                    assertThat(sql).contains("UNION ALL", "AS storage_day").doesNotContain("COUNT(*)");
                    assertBinding(parameters, "fromAt", DAY.minusDays(1).atStartOfDay(), storageZone, calendar);
                    assertBinding(parameters, "beforeAt", DAY.plusDays(1).atStartOfDay(), storageZone, calendar);
                    return List.of(storageTime(BEFORE_MIDNIGHT, storageZone).toLocalDate(),
                            storageTime(AFTER_MIDNIGHT, storageZone).toLocalDate()).stream().distinct().toList();
                });
        when(jdbc.query(startsWith("SELECT days.business_day"), any(SqlParameterSource.class),
                org.mockito.ArgumentMatchers.<RowMapper<DateGroup>>any())).thenAnswer(call -> {
                    String sql = call.getArgument(0);
                    SqlParameterSource parameters = call.getArgument(1);
                    RowMapper<DateGroup> mapper = call.getArgument(2);
                    assertThat(sql).contains("COUNT(*)", "GROUP BY days.business_day", "orders.grouped_at < days.day_end")
                            .doesNotContain("GROUP BY grouped_at");
                    assertThat(parameters.getValue("day0")).isEqualTo(DAY.toString());
                    assertThat(parameters.getValue("day1")).isEqualTo(DAY.minusDays(1).toString());
                    assertBinding(parameters, "start0", DAY.atStartOfDay(), storageZone, calendar);
                    assertBinding(parameters, "end0", DAY.plusDays(1).atStartOfDay(), storageZone, calendar);
                    assertBinding(parameters, "start1", DAY.minusDays(1).atStartOfDay(), storageZone, calendar);
                    assertBinding(parameters, "end1", DAY.atStartOfDay(), storageZone, calendar);
                    return List.of(mapper.mapRow(groupRow(DAY, 10_000L), 0), mapper.mapRow(groupRow(DAY.minusDays(1), 2), 1));
                });

        assertThat(repository.findGroups(FILTER, DAY.minusDays(1), DAY))
                .containsExactly(new DateGroup(DAY, 10_000L), new DateGroup(DAY.minusDays(1), 2));
    }

    @Test
    void batchesUnboundedHistoryByBusinessDayWithoutDuplicates() {
        configureTimestampMapping("UTC", false);
        when(jdbc.query(startsWith("SELECT DISTINCT storage_day"), any(SqlParameterSource.class),
                org.mockito.ArgumentMatchers.<RowMapper<LocalDate>>any())).thenReturn(
                        IntStream.range(0, 40).mapToObj(DAY::minusDays).toList());
        when(jdbc.query(startsWith("SELECT days.business_day"), any(SqlParameterSource.class),
                org.mockito.ArgumentMatchers.<RowMapper<DateGroup>>any())).thenAnswer(call -> {
                    SqlParameterSource parameters = call.getArgument(1);
                    assertThat(parameters.hasValue("day31")).isFalse();
                    return IntStream.range(0, 31).mapToObj(index -> "day" + index).filter(parameters::hasValue)
                            .map(name -> LocalDate.parse((String) parameters.getValue(name)))
                            .filter(day -> !day.isAfter(DAY) && !day.isBefore(DAY.minusDays(39)))
                            .map(day -> new DateGroup(day, 1L)).toList();
                });

        assertThat(repository.findGroups(FILTER, null, null))
                .extracting(DateGroup::date).containsExactlyElementsOf(IntStream.range(0, 40).mapToObj(DAY::minusDays).toList());
        verify(jdbc, times(2)).query(startsWith("SELECT days.business_day"), any(SqlParameterSource.class),
                org.mockito.ArgumentMatchers.<RowMapper<DateGroup>>any());
    }

    @ParameterizedTest(name = "JDBC 存储时区 {0}，Hibernate 显式日历 {1}，续页定位使用原始排序时间")
    @CsvSource({"UTC, false", "-11:00, true", "+05:45, true"})
    void filtersTheBusinessDayAndPagesWithTheExactStoragePosition(String zone, boolean calendar) throws SQLException {
        ZoneId storageZone = configureTimestampMapping(zone, calendar);
        Cursor first = new Cursor(AFTER_MIDNIGHT, storageTime(AFTER_MIDNIGHT, storageZone), "DEBUG", 51L);
        when(jdbc.query(anyString(), any(SqlParameterSource.class), org.mockito.ArgumentMatchers.<RowMapper<PositionedOrder>>any()))
                .thenAnswer(call -> {
                    String sql = call.getArgument(0);
                    SqlParameterSource parameters = call.getArgument(1);
                    RowMapper<PositionedOrder> mapper = call.getArgument(2);
                    assertThat(sql).contains("CAST(:cursorTime AS DATETIME(6))", "ORDER BY grouped_at DESC, order_type ASC, id DESC");
                    assertBinding(parameters, "fromAt", DAY.atStartOfDay(), storageZone, calendar);
                    assertBinding(parameters, "beforeAt", DAY.plusDays(1).atStartOfDay(), storageZone, calendar);
                    assertThat(parameters.getValue("cursorTime"))
                            .isEqualTo(DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss").format(first.storageTime()));
                    ResultSet repair = orderRow(AFTER_MIDNIGHT, storageZone, calendar);
                    when(repair.getString("order_type")).thenReturn("REPAIR");
                    when(repair.getLong("id")).thenReturn(52L);
                    return List.of(mapper.mapRow(repair, 0));
                });

        List<PositionedOrder> page = repository.findOrders(FILTER, DAY, first, 2);

        assertThat(page).singleElement().satisfies(item -> {
            assertThat(item.order().groupedAt()).isEqualTo(AFTER_MIDNIGHT);
            assertThat(item.cursor()).isEqualTo(new Cursor(AFTER_MIDNIGHT, first.storageTime(), "REPAIR", 52L));
        });
    }

    @Test
    void appliesBoundLiteralOrderNumberSubstringToGroupsAndPages() {
        configureTimestampMapping("UTC", false);
        String keyword = "42%_A";
        Filter filter = new Filter(27L, true, true, null,
                new Dimensions(null, null, null, null, null, keyword, null));
        when(jdbc.query(startsWith("SELECT DISTINCT storage_day"), any(SqlParameterSource.class),
                org.mockito.ArgumentMatchers.<RowMapper<LocalDate>>any())).thenReturn(List.of(DAY));
        when(jdbc.query(startsWith("SELECT days.business_day"), any(SqlParameterSource.class),
                org.mockito.ArgumentMatchers.<RowMapper<DateGroup>>any())).thenReturn(List.of(new DateGroup(DAY, 1)));

        when(jdbc.query(startsWith("SELECT * FROM ("), any(SqlParameterSource.class),
                org.mockito.ArgumentMatchers.<RowMapper<PositionedOrder>>any())).thenReturn(List.of());

        repository.findGroups(filter, DAY, DAY);
        repository.findOrders(filter, DAY, null, 20);

        // 三处查询均绑定原始关键词，LOCATE 按字面量匹配两类单号。
        verify(jdbc, times(3)).query(
                argThat(sql -> sql.contains("LOCATE(:orderNo, order_no) > 0")
                        && sql.contains("LOCATE(:orderNo, repair_no) > 0") && !sql.contains(keyword)),
                argThat((SqlParameterSource parameters) -> keyword.equals(parameters.getValue("orderNo"))),
                org.mockito.ArgumentMatchers.<RowMapper<Object>>any());
    }

    @Test
    void countsAndFiltersPendingHelpersWithoutDuplicatingOrders() {
        configureTimestampMapping("UTC", false);
        repository.countPending(27L);
        repository.findOrders(new Filter(27L, false, true, "WAIT_ACCEPT",
                new Dimensions(null, 8L, null, null, null, null, null)), DAY, null, 20);

        verify(jdbc).queryForObject(argThat(sql -> sql.contains("EXISTS (SELECT 1 FROM repair_assignment")
                        && sql.contains("a.status = 'PENDING'") && sql.contains("a.participant_role = 'HELPER'")),
                any(SqlParameterSource.class), org.mockito.ArgumentMatchers.<RowMapper<Object>>any());
        verify(jdbc).query(argThat(sql -> sql.contains("status = 'WAIT_ACCEPT' AND assignee_id = :assigneeId")
                        && sql.contains("OR EXISTS") && sql.contains("a.status = 'PENDING' AND a.employee_id = :assigneeId")
                        && sql.contains("a.round_no = repair_order.current_round_no") && !sql.contains("status = :status")),
                any(SqlParameterSource.class), org.mockito.ArgumentMatchers.<RowMapper<Object>>any());
    }

    private ZoneId configureTimestampMapping(String zone, boolean calendar) {
        ZoneId storage = ZoneId.of(zone);
        SharedSessionContractImplementor session = mock(SharedSessionContractImplementor.class, RETURNS_DEEP_STUBS);
        when(entityManager.unwrap(SharedSessionContractImplementor.class)).thenReturn(session);
        when(session.getJdbcTimeZone()).thenReturn(calendar ? TimeZone.getTimeZone(storage) : null);
        when(session.getFactory().getMappingMetamodel().getEntityDescriptor(DebugOrder.class)
                .findAttributeMapping("createdTime").getSingleJdbcMapping().getJdbcType()).thenReturn(TimestampJdbcType.INSTANCE);
        return storage;
    }

    private ResultSet groupRow(LocalDate day, long count) throws SQLException {
        ResultSet row = mock(ResultSet.class);
        when(row.getObject("business_day", LocalDate.class)).thenReturn(day);
        when(row.getLong("order_count")).thenReturn(count);
        return row;
    }

    private ResultSet orderRow(LocalDateTime businessTime, ZoneId storageZone, boolean calendar) throws SQLException {
        ResultSet row = mock(ResultSet.class);
        LocalDateTime storageTime = storageTime(businessTime, storageZone);
        Timestamp nativeTimestamp = Timestamp.from(storageTime.atZone(storageZone).toInstant());
        when(row.findColumn("grouped_at")).thenReturn(1);
        when(row.getObject("grouped_at", LocalDateTime.class)).thenReturn(storageTime);
        if (calendar) {
            when(row.getTimestamp(eq(1), argThat(value -> value.getTimeZone().toZoneId().getRules().equals(storageZone.getRules()))))
                    .thenReturn(nativeTimestamp);
        } else {
            when(row.getTimestamp(1)).thenReturn(nativeTimestamp);
        }
        return row;
    }

    private void assertBinding(SqlParameterSource parameters, String key, LocalDateTime businessTime, ZoneId storageZone,
                               boolean calendar) throws SQLException {
        SqlTypeValue binder = (SqlTypeValue) parameters.getValue(key);
        PreparedStatement statement = mock(PreparedStatement.class);
        binder.setTypeValue(statement, 1, parameters.getSqlType(key), null);
        Timestamp storageTimestamp = Timestamp.from(storageTime(businessTime, storageZone).atZone(storageZone).toInstant());
        if (calendar) {
            verify(statement).setTimestamp(eq(1), eq(storageTimestamp), argThat((Calendar value) ->
                    value.getTimeZone().toZoneId().getRules().equals(storageZone.getRules())));
        } else {
            verify(statement).setTimestamp(1, storageTimestamp);
        }
    }

    private LocalDateTime storageTime(LocalDateTime businessTime, ZoneId storageZone) {
        return Timestamp.valueOf(businessTime).toInstant().atZone(storageZone).toLocalDateTime();
    }
}
