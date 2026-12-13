package com.scxd.gig.app.server.workbench.repository;

import com.scxd.gig.app.server.workbench.dto.WorkbenchGroupsDTO.DateGroup;
import com.scxd.gig.app.server.workbench.dto.WorkbenchOrdersDTO.Order;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.temporal.ChronoField;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** 主任工作台的跨业务只读查询。 */
@Repository
@RequiredArgsConstructor
public class WorkbenchOrderRepository {

    private static final String DEBUG_DATE = "COALESCE(first_dispatched_at, created_time)";
    private static final String REPAIR_DATE = "dispatched_at";
    private static final int DAYS_PER_GROUP_QUERY = 31;

    // JDBC 存储与 JVM 时间的时差至多跨两个日历日（Java 的两个时区偏移分别在 ±18 小时内）。
    private static final int NEIGHBORING_DAYS = 2;

    private static final DateTimeFormatter STORAGE_TIMESTAMP = new DateTimeFormatterBuilder()
            .appendPattern("uuuu-MM-dd HH:mm:ss")
            .appendFraction(ChronoField.NANO_OF_SECOND, 0, 6, true)
            .toFormatter();

    private static final String DEBUG_ORDERS = """
            SELECT id, 'DEBUG' AS order_type, order_no, status, %s AS grouped_at,
                   CASE WHEN first_dispatched_at IS NULL THEN 'CREATED' ELSE 'FIRST_DISPATCH' END AS group_source,
                   machine_code, machine_name, product_model, process_name,
                   NULL AS object_name, NULL AS fault_description, assignee_snapshot
            FROM debug_order
            """.formatted(DEBUG_DATE);

    private static final String REPAIR_ORDERS = """
            SELECT id, 'REPAIR' AS order_type, repair_no AS order_no, status, dispatched_at AS grouped_at,
                   'REPORTED' AS group_source, machine_code, machine_name, NULL AS product_model,
                   NULL AS process_name, object_name, fault_description, assignee_snapshot
            FROM repair_order
            """;

    private final NamedParameterJdbcTemplate jdbc;
    private final EntityManager entityManager;

    /** 在数据库按相同筛选聚合完整结果，组数不受组内分页影响。 */
    public List<DateGroup> findGroups(Filter filter, LocalDate from, LocalDate to) {
        WorkbenchTimestamp timestamp = WorkbenchTimestamp.from(entityManager);
        List<LocalDate> days = candidateBusinessDays(timestamp, filter, from, to);
        List<DateGroup> groups = new ArrayList<>();
        for (int offset = 0; offset < days.size(); offset += DAYS_PER_GROUP_QUERY) {
            List<LocalDate> batch = days.subList(offset, Math.min(offset + DAYS_PER_GROUP_QUERY, days.size()));
            groups.addAll(countBusinessDays(timestamp, filter, batch));
        }
        return groups;
    }

    private List<LocalDate> candidateBusinessDays(WorkbenchTimestamp timestamp, Filter filter, LocalDate from, LocalDate to) {
        String debug = "SELECT DISTINCT DATE(" + DEBUG_DATE + ") AS storage_day FROM debug_order\n";
        String repair = "SELECT DISTINCT DATE(" + REPAIR_DATE + ") AS storage_day FROM repair_order\n";
        String sql = "SELECT DISTINCT storage_day FROM (" + union(filter, debug, repair, from, to) + ") storage_days";
        List<LocalDate> storageDays = jdbc.query(sql, parameters(timestamp, filter, from, to),
                (row, index) -> row.getObject("storage_day", LocalDate.class));
        // 存储日期仅缩小候选范围，实际组数由经过 Hibernate 转换的半开区间决定。
        return storageDays.stream()
                .flatMap(day -> day.minusDays(NEIGHBORING_DAYS).datesUntil(day.plusDays(NEIGHBORING_DAYS + 1)))
                .filter(day -> (from == null || !day.isBefore(from)) && (to == null || !day.isAfter(to)))
                .distinct()
                .sorted(Comparator.reverseOrder())
                .toList();
    }

    private List<DateGroup> countBusinessDays(WorkbenchTimestamp timestamp, Filter filter, List<LocalDate> days) {
        LocalDate from = days.get(days.size() - 1);
        LocalDate to = days.get(0);
        MapSqlParameterSource params = parameters(timestamp, filter, from, to);
        List<String> dayRanges = new ArrayList<>(days.size());
        for (int index = 0; index < days.size(); index++) {
            LocalDate day = days.get(index);
            dayRanges.add("""
                    SELECT CAST(:day%d AS DATE) AS business_day,
                           CAST(:start%d AS DATETIME(6)) AS day_start,
                           CAST(:end%d AS DATETIME(6)) AS day_end
                    """.formatted(index, index, index));
            params.addValue("day" + index, day.toString())
                    .addValue("start" + index, timestamp.parameter(day.atStartOfDay()))
                    .addValue("end" + index, timestamp.parameter(day.plusDays(1).atStartOfDay()));
        }
        String debug = "SELECT " + DEBUG_DATE + " AS grouped_at FROM debug_order\n";
        String repair = "SELECT " + REPAIR_DATE + " AS grouped_at FROM repair_order\n";
        String sql = """
                SELECT days.business_day, COUNT(*) AS order_count
                FROM (%s) days
                JOIN (%s) orders ON orders.grouped_at >= days.day_start AND orders.grouped_at < days.day_end
                GROUP BY days.business_day ORDER BY days.business_day DESC
                """.formatted(String.join(" UNION ALL ", dayRanges), union(filter, debug, repair, from, to));
        return jdbc.query(sql, params, (row, index) ->
                new DateGroup(row.getObject("business_day", LocalDate.class), row.getLong("order_count")));
    }

    /** 在两条业务线上统一排序，用时间、业务类型和表内主键作为稳定的游标。 */
    public List<PositionedOrder> findOrders(Filter filter, LocalDate date, Cursor after, int limit) {
        WorkbenchTimestamp timestamp = WorkbenchTimestamp.from(entityManager);
        MapSqlParameterSource params = parameters(timestamp, filter, date, date).addValue("limit", limit);
        String sql = "SELECT * FROM (" + union(filter, DEBUG_ORDERS, REPAIR_ORDERS, date, date) + ") orders\n";
        if (after != null) {
            sql += """
                    WHERE grouped_at < CAST(:cursorTime AS DATETIME(6))
                       OR (grouped_at = CAST(:cursorTime AS DATETIME(6)) AND order_type > :cursorType)
                       OR (grouped_at = CAST(:cursorTime AS DATETIME(6)) AND order_type = :cursorType AND id < :cursorId)
                    """;
            params.addValue("cursorTime", STORAGE_TIMESTAMP.format(after.storageTime()))
                    .addValue("cursorType", after.type()).addValue("cursorId", after.id());
        }
        sql += "ORDER BY grouped_at DESC, order_type ASC, id DESC LIMIT :limit";
        return jdbc.query(sql, params, (row, index) -> {
            String type = row.getString("order_type");
            LocalDateTime time = timestamp.read(row, "grouped_at");
            Order order = new Order(type, row.getString("order_no"), row.getString("status"), time,
                    row.getString("group_source"), row.getString("machine_code"), row.getString("machine_name"),
                    row.getString("product_model"), row.getString("process_name"), row.getString("object_name"),
                    row.getString("fault_description"), row.getString("assignee_snapshot"));
            LocalDateTime storageTime = row.getObject("grouped_at", LocalDateTime.class);
            return new PositionedOrder(order, new Cursor(time, storageTime, type, row.getLong("id")));
        });
    }

    /** 主修和协作各自应答。用存在性判断让首页计数和点开后的列表都按单去重。 */
    private static String repairParticipation(boolean pending, boolean byEmployee) {
        String main = pending ? "status = 'WAIT_ACCEPT'" : "assignee_id = :assigneeId";
        String helper = pending ? "a.status = 'PENDING'" : "a.status IN ('PENDING','ACTIVE')";
        if (pending && byEmployee) {
            main += " AND assignee_id = :assigneeId";
        }
        if (byEmployee) {
            helper += " AND a.employee_id = :assigneeId";
        }
        return """
                ((%s) OR EXISTS (SELECT 1 FROM repair_assignment a
                    WHERE a.repair_no = repair_order.repair_no AND a.round_no = repair_order.current_round_no
                    AND a.participant_role = 'HELPER' AND %s))
                """.formatted(main, helper);
    }

    /** 计入本车间各业务线的当前待接单，以及仍待检验的调试单。 */
    public PendingCounts countPending(long workshopId) {
        String sql = """
                SELECT
                    (SELECT COUNT(*) FROM debug_order WHERE workshop_id = :workshopId AND status = 'WAIT_ACCEPT')
                    + (SELECT COUNT(*) FROM repair_order WHERE workshop_id = :workshopId AND %s)
                      AS wait_accept_count,
                    (SELECT COUNT(*) FROM debug_order WHERE workshop_id = :workshopId AND status = 'WAIT_INSPECT')
                      AS wait_inspect_count,
                    (SELECT COUNT(*) FROM debug_order WHERE workshop_id = :workshopId AND status = 'PENDING_PREP')
                      AS prep_count,
                    (SELECT COUNT(*) FROM debug_order WHERE workshop_id = :workshopId AND status NOT IN ('QUALIFIED','VOIDED'))
                    + (SELECT COUNT(*) FROM repair_order WHERE workshop_id = :workshopId AND status NOT IN ('SUCCESS','VOIDED'))
                      AS active_count
                """.formatted(repairParticipation(true, false));
        return jdbc.queryForObject(sql, new MapSqlParameterSource("workshopId", workshopId), (row, index) ->
                new PendingCounts(row.getLong("wait_accept_count"), row.getLong("wait_inspect_count"), row.getLong("prep_count"), row.getLong("active_count")));
    }

    private String union(Filter filter, String debug, String repair, LocalDate from, LocalDate to) {
        List<String> queries = new ArrayList<>(2);
        if (filter.debug()) {
            queries.add(debug + criteria(filter, true, DEBUG_DATE, from, to));
        }
        if (filter.repair()) {
            queries.add(repair + criteria(filter, false, REPAIR_DATE, from, to));
        }
        return String.join(" UNION ALL ", queries);
    }

    private String criteria(Filter filter, boolean debug, String dateExpression, LocalDate from, LocalDate to) {
        String result = "WHERE workshop_id = :workshopId AND " + dateExpression + " IS NOT NULL";
        Dimensions dimensions = filter.dimensions();
        boolean repairInbox = !debug && "WAIT_ACCEPT".equals(filter.status());
        if (filter.status() != null && !repairInbox) {
            result += " AND status = :status";
        }
        if (!debug && (repairInbox || dimensions.assigneeId() != null)) {
            result += " AND " + repairParticipation(repairInbox, dimensions.assigneeId() != null);
        }
        if (dimensions.machine() != null) {
            result += " AND (machine_code = :machine OR machine_name = :machine)";
        }
        if (debug && dimensions.assigneeId() != null) {
            result += " AND current_assignee_id = :assigneeId";
        }
        if (dimensions.orderNo() != null) {
            // LOCATE 使用字面量子串，百分号和下划线不具有通配含义。
            result += debug ? " AND LOCATE(:orderNo, order_no) > 0" : " AND LOCATE(:orderNo, repair_no) > 0";
        }
        if (debug) {
            if (dimensions.product() != null) result += " AND product_model = :product";
            if (dimensions.process() != null) result += " AND process_name = :process";
            if (dimensions.preparationStatus() != null) result += " AND preparation_status = :preparationStatus";
        } else if (dimensions.faultType() != null) {
            result += " AND fault_type = :faultType";
        }
        if (from != null) {
            result += " AND " + dateExpression + " >= :fromAt";
        }
        if (to != null) {
            result += " AND " + dateExpression + " < :beforeAt";
        }
        return result;
    }

    private MapSqlParameterSource parameters(WorkbenchTimestamp timestamp, Filter filter, LocalDate from, LocalDate to) {
        return new MapSqlParameterSource("workshopId", filter.workshopId())
                .addValue("status", filter.status())
                .addValue("machine", filter.dimensions().machine())
                .addValue("assigneeId", filter.dimensions().assigneeId())
                .addValue("orderNo", filter.dimensions().orderNo())
                .addValue("product", filter.dimensions().product())
                .addValue("process", filter.dimensions().process())
                .addValue("preparationStatus", filter.dimensions().preparationStatus())
                .addValue("faultType", filter.dimensions().faultType())
                .addValue("fromAt", from == null ? null : timestamp.parameter(from.atStartOfDay()))
                .addValue("beforeAt", to == null ? null : timestamp.parameter(to.plusDays(1).atStartOfDay()));
    }

    public record Dimensions(String machine, Long assigneeId, String product, String process,
                             String faultType, String orderNo, String preparationStatus) {
        public static final Dimensions EMPTY = new Dimensions(null, null, null, null, null, null, null);
    }

    public record Filter(long workshopId, boolean debug, boolean repair, String status, Dimensions dimensions) {
        public Filter(long workshopId, boolean debug, boolean repair, String status) {
            this(workshopId, debug, repair, status, Dimensions.EMPTY);
        }
    }

    /** 游标同时保留显示时间和数据库排序值，续查时直接比较原始排序值。 */
    public record Cursor(LocalDateTime time, LocalDateTime storageTime, String type, long id) {
    }

    public record PositionedOrder(Order order, Cursor cursor) {
    }

    public record PendingCounts(long waitAcceptCount, long waitInspectCount, long prepCount, long activeCount) {
        public PendingCounts(long waitAcceptCount, long waitInspectCount) {
            this(waitAcceptCount, waitInspectCount, 0, 0);
        }
    }
}
