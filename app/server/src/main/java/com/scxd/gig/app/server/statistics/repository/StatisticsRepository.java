package com.scxd.gig.app.server.statistics.repository;

import com.scxd.gig.app.server.security.AppDirectorAccess.StatisticsScope;
import com.scxd.gig.app.server.statistics.dto.StatisticsOrder;
import com.scxd.gig.app.server.statistics.dto.StatisticsPersonnel;
import com.scxd.gig.app.server.statistics.dto.StatisticsQuery;
import com.scxd.gig.app.server.statistics.dto.StatisticsSummary;
import com.scxd.gig.app.server.statistics.dto.StatisticsTotals;
import com.scxd.gig.app.server.workbench.repository.WorkbenchTimestamp;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.util.List;

/** 基于现有工单、派次和轮次的只读日月统计。 */
@Repository
@RequiredArgsConstructor
public class StatisticsRepository {

    private static final int PAGE_SIZE = 30;
    private final EntityManager entityManager;
    private final NamedParameterJdbcTemplate jdbc;

    /** 日期按半开区间绑定，汇总及列表复用同一组过滤条件。 */
    public StatisticsSummary query(boolean debug, StatisticsQuery query, StatisticsScope scope,
                                   LocalDate start, LocalDate before, int page) {
        var timestamp = WorkbenchTimestamp.from(entityManager);
        var params = new MapSqlParameterSource("workshop", scope.workshopId())
                .addValue("start", timestamp.parameter(start.atStartOfDay()))
                .addValue("before", timestamp.parameter(before.atStartOfDay()))
                .addValue("limit", PAGE_SIZE + 1)
                .addValue("offset", (page - 1L) * PAGE_SIZE);
        String base = debug ? debugRows() : repairRows();
        String date = debug ? "COALESCE(o.first_dispatched_at, o.created_time)" : "o.dispatched_at";
        base += " WHERE o.workshop_id = :workshop AND " + date + " >= :start AND " + date + " < :before";
        String assignee = debug ? "first_dispatch.assignee_id" : "o.assignee_id";
        if (scope.assigneeId() != null) {
            params.addValue("self", scope.assigneeId());
            // 调试按首次被派人员归属，历史被派人员仍可查看该单详情。
            base += " AND " + assignee + " = :self";
        }
        if (query.assigneeId() != null) {
            params.addValue("assignee", query.assigneeId());
            base += " AND " + assignee + " = :assignee";
        }
        if (StringUtils.hasText(query.machine())) {
            params.addValue("machine", query.machine().trim());
            base += " AND (o.machine_code = :machine OR o.machine_name = :machine)";
        }
        if (debug) {
            base += dimension(params, "product", "o.product_model", query.product());
            base += dimension(params, "process", "o.process_name", query.process());
        } else {
            base += dimension(params, "faultType", "o.fault_type", query.faultType());
        }

        // 摘要与下钻在同一快照中复用完全相同的选单和指标条件。
        String rows = " FROM (" + base + ") stats ";
        StatisticsTotals totals = jdbc.queryForObject("""
                SELECT COALESCE(SUM(valid),0) AS total, COALESCE(SUM(valid AND finished),0) AS completed,
                       COALESCE(SUM(valid AND NOT finished),0) AS active,
                       COALESCE(SUM(valid AND reworks > 0),0) AS rework_orders,
                       COALESCE(SUM(IF(valid,reworks,0)),0) AS rework_count,
                       COALESCE(SUM(valid AND feedbacks > 0),0) AS feedback_orders,
                       COALESCE(SUM(IF(valid,feedbacks,0)),0) AS feedback_count,
                       COALESCE(SUM(voided AND NOT dispatched),0) AS pre_dispatch_voided,
                       COALESCE(SUM(preparing),0) AS preparing, COALESCE(SUM(voided AND dispatched),0) AS voided,
                       AVG(IF(valid,response_minutes,NULL)) AS response_avg,
                       COUNT(IF(valid,response_minutes,NULL)) AS response_samples,
                       AVG(IF(valid AND finished,repair_minutes,NULL)) AS repair_avg,
                       COUNT(IF(valid AND finished,repair_minutes,NULL)) AS repair_samples,
                       AVG(IF(valid AND finished,cycle_minutes,NULL)) AS cycle_avg,
                       COUNT(IF(valid AND finished,cycle_minutes,NULL)) AS cycle_samples
                """ + rows, params, (row, index) -> new StatisticsTotals(
                        row.getLong("total"), row.getLong("completed"), row.getLong("active"),
                        row.getLong("rework_orders"), row.getLong("rework_count"),
                        row.getLong("feedback_orders"), row.getLong("feedback_count"),
                        row.getLong("pre_dispatch_voided"), row.getLong("preparing"), row.getLong("voided"),
                        row.getBigDecimal("response_avg"), row.getLong("response_samples"),
                        row.getBigDecimal("repair_avg"), row.getLong("repair_samples"),
                        row.getBigDecimal("cycle_avg"), row.getLong("cycle_samples")));
        var metric = query.metric();
        List<StatisticsOrder> orders = metric == null ? List.of() : jdbc.query(
                "SELECT order_no, status, machine_name, attribution" + rows + " WHERE " + metric.condition()
                        + " ORDER BY attribution DESC, id DESC LIMIT :limit OFFSET :offset", params,
                (row, index) -> new StatisticsOrder(row.getString("order_no"), row.getString("status"),
                        row.getString("machine_name"), timestamp.read(row, "attribution")));
        // 下钻和个人视角无需重复返回人员列表；主任摘要可点首次归属人员继续筛选。
        List<StatisticsPersonnel> personnel = debug && scope.assigneeId() == null && metric == null
                ? jdbc.query("""
                        SELECT first_assignee_id, MAX(first_assignee_snapshot) AS assignee_snapshot,
                               COUNT(*) AS total, SUM(finished) AS completed, SUM(NOT finished) AS active
                        """ + rows + """
                        WHERE valid AND first_assignee_id IS NOT NULL
                        GROUP BY first_assignee_id ORDER BY total DESC, first_assignee_id
                        """, params, (row, index) -> new StatisticsPersonnel(row.getLong("first_assignee_id"),
                        row.getString("assignee_snapshot"), row.getLong("total"), row.getLong("completed"),
                        row.getLong("active"))) : List.of();
        return new StatisticsSummary(scope.assigneeId() == null ? "WORKSHOP" : "SELF", start, before, totals,
                orders.stream().limit(PAGE_SIZE).toList(), orders.size() > PAGE_SIZE, personnel);
    }

    private static String dimension(MapSqlParameterSource params, String key, String column, String value) {
        if (!StringUtils.hasText(value)) {
            return "";
        }
        params.addValue(key, value.trim());
        return " AND " + column + " = :" + key;
    }

    /** 已派单固定取首次派发；派前准备和作废按创建日单列。 */
    private static String debugRows() {
        return """
                SELECT o.id, o.order_no, o.status, o.machine_name,
                       first_dispatch.assignee_id AS first_assignee_id,
                       first_dispatch.assignee_snapshot AS first_assignee_snapshot,
                       COALESCE(o.first_dispatched_at, o.created_time) AS attribution,
                       o.first_dispatched_at IS NOT NULL AND o.status <> 'VOIDED' AS valid,
                       o.first_dispatched_at IS NOT NULL AS dispatched, o.status = 'QUALIFIED' AS finished, o.status = 'VOIDED' AS voided,
                       o.first_dispatched_at IS NULL AND o.status = 'PENDING_PREP' AS preparing,
                       COALESCE(o.rework_count,0) AS reworks,
                       (SELECT COUNT(*) FROM debug_feedback f WHERE f.order_no = o.order_no) AS feedbacks,
                       NULL AS response_minutes, NULL AS repair_minutes, NULL AS cycle_minutes
                FROM debug_order o
                LEFT JOIN debug_dispatch first_dispatch
                    ON first_dispatch.order_no = o.order_no AND first_dispatch.dispatch_no = 1
                """;
    }

    /** 首轮时间成对才计响应，维修工时汇总具备起止时间的历轮，成功单才进入周期样本。 */
    private static String repairRows() {
        return """
                SELECT o.id, o.repair_no AS order_no, o.status, o.machine_name, o.dispatched_at AS attribution,
                       o.status <> 'VOIDED' AS valid, 1 AS dispatched, o.status = 'SUCCESS' AS finished,
                       o.status = 'VOIDED' AS voided, 0 AS preparing,
                       COALESCE(o.rework_count,0) AS reworks, 0 AS feedbacks,
                       CASE WHEN o.accepted_at <= first_round.started_at
                            THEN TIMESTAMPDIFF(MINUTE,o.accepted_at,first_round.started_at) END AS response_minutes,
                       (SELECT SUM(TIMESTAMPDIFF(MINUTE,r.started_at,r.finished_at))
                        FROM repair_round r WHERE r.repair_no = o.repair_no AND r.started_at <= r.finished_at)
                           AS repair_minutes,
                       CASE WHEN o.dispatched_at <= o.done_at
                            THEN TIMESTAMPDIFF(MINUTE,o.dispatched_at,o.done_at) END AS cycle_minutes
                FROM repair_order o
                LEFT JOIN repair_round first_round ON first_round.repair_no = o.repair_no AND first_round.round_no = 1
                """;
    }

}
