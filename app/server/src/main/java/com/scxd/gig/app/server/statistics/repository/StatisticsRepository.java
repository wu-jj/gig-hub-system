package com.scxd.gig.app.server.statistics.repository;

import com.scxd.gig.app.server.security.AppDirectorAccess.StatisticsScope;
import com.scxd.gig.app.server.statistics.dto.StatisticsOrder;
import com.scxd.gig.app.server.statistics.dto.StatisticsPersonnel;
import com.scxd.gig.app.server.statistics.dto.StatisticsQuery;
import com.scxd.gig.app.server.statistics.dto.StatisticsSummary;
import com.scxd.gig.app.server.statistics.dto.StatisticsTotals;
import com.scxd.gig.app.server.statistics.dto.StatisticsTiming;
import com.scxd.gig.app.server.statistics.enums.StatisticsMetric;
import com.scxd.gig.app.server.workbench.repository.WorkbenchTimestamp;
import com.scxd.gig.util.TimeUtil;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.util.StringUtils;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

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
        var queriedAt = TimeUtil.now();
        var params = new MapSqlParameterSource("workshop", scope.workshopId())
                .addValue("queriedAt", timestamp.parameter(queriedAt))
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
        if (StringUtils.hasText(query.status())) {
            base += dimension(params, "status", "o.status", query.status().toUpperCase(Locale.ROOT));
        }
        if (debug) {
            if (query.lineId() != null) {
                params.addValue("line", query.lineId());
                base += " AND o.line_id = :line";
            }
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
                       AVG(IF(%3$s,repair_minutes,NULL)) AS repair_avg,
                       COUNT(IF(%3$s,repair_minutes,NULL)) AS repair_samples,
                       AVG(IF(valid AND finished,cycle_minutes,NULL)) AS cycle_avg,
                       COUNT(IF(valid AND finished,cycle_minutes,NULL)) AS cycle_samples,
                       COUNT(IF(%1$s,1,NULL)) AS abnormal_orders,
                       COUNT(IF(valid AND finished,missing,NULL)) AS missing_orders,
                       COUNT(IF(valid AND finished AND cycle_minutes IS NOT NULL,on_time,NULL)) AS on_time_base,
                       COUNT(IF(%2$s,1,NULL)) AS on_time_orders,
                       COUNT(IF(valid AND finished AND first_fix,1,NULL)) AS first_fix_orders,
                       AVG(IF(%4$s,wait_minutes,NULL)) AS wait_avg,
                       COUNT(IF(%4$s,wait_minutes,NULL)) AS wait_samples
                """.formatted(StatisticsMetric.ABNORMAL.condition(), StatisticsMetric.ON_TIME.condition(),
                        StatisticsMetric.REPAIR_TIME.condition(), StatisticsMetric.WAIT.condition())
                + rows, params, (row, index) -> new StatisticsTotals(
                        row.getLong("total"), row.getLong("completed"), row.getLong("active"),
                        row.getLong("rework_orders"), row.getLong("rework_count"),
                        row.getLong("feedback_orders"), row.getLong("feedback_count"),
                        row.getLong("pre_dispatch_voided"), row.getLong("preparing"), row.getLong("voided"),
                        row.getBigDecimal("response_avg"), row.getLong("response_samples"),
                        row.getBigDecimal("repair_avg"), row.getLong("repair_samples"),
                        row.getBigDecimal("cycle_avg"), row.getLong("cycle_samples"),
                        row.getLong("abnormal_orders"), row.getLong("missing_orders"),
                        row.getLong("on_time_base"), row.getLong("on_time_orders"), row.getLong("first_fix_orders"),
                        row.getBigDecimal("wait_avg"), row.getLong("wait_samples")));
        var metric = query.metric();
        List<StatisticsOrder> orders = metric == null ? List.of() : jdbc.query(
                "SELECT *" + rows + " WHERE " + metric.condition()
                        + " ORDER BY attribution DESC, id DESC LIMIT :limit OFFSET :offset", params,
                (row, index) -> new StatisticsOrder(row.getString("order_no"), row.getString("status"),
                        row.getString("machine_name"), timestamp.read(row, "attribution"),
                        row.getString("assignee_snapshot"), row.getLong("reworks"), row.getLong("feedbacks"),
                        debug ? null : timing(row), row.getString("machine_code"), row.getString("title"),
                        row.getString("subtitle"), row.getBoolean("dispatched"), row.getBoolean("urgent"),
                        row.getBoolean("preparation_incomplete")));
        // 调试人员按首次派发归属，维修按主单主修归属；个人查询不额外返回同车间人员。
        List<StatisticsPersonnel> personnel = scope.assigneeId() == null
                ? jdbc.query("""
                        SELECT assignee_id, MAX(assignee_snapshot) AS assignee_snapshot,
                               SUM(valid) AS total, SUM(valid AND finished) AS completed, SUM(valid AND NOT finished) AS active,
                               SUM(valid AND reworks > 0) AS rework_orders, SUM(preparing) AS preparing
                        """ + rows + """
                        WHERE (valid OR preparing) AND assignee_id IS NOT NULL
                        GROUP BY assignee_id ORDER BY total DESC, assignee_id
                        """, params, (row, index) -> new StatisticsPersonnel(row.getLong("assignee_id"),
                        row.getString("assignee_snapshot"), row.getLong("total"), row.getLong("completed"),
                        row.getLong("active"), row.getLong("rework_orders"), row.getLong("preparing"))) : List.of();
        // 空周期也展示授权车间名称，个人摘要使用本人姓名。
        String workshopName = scope.assigneeId() == null
                ? jdbc.queryForObject("SELECT MAX(name) FROM workshop WHERE id = :workshop", params, String.class) : null;
        return new StatisticsSummary(scope.assigneeId() == null ? "WORKSHOP" : "SELF", start, before, totals,
                orders.stream().limit(PAGE_SIZE).toList(), orders.size() > PAGE_SIZE, personnel, queriedAt, workshopName);
    }

    private static StatisticsTiming timing(ResultSet row) throws SQLException {
        return new StatisticsTiming(minutes(row, "response_minutes"), minutes(row, "repair_minutes"),
                minutes(row, "cycle_minutes"), minutes(row, "downtime_minutes"),
                row.getString("anomaly"), row.getString("missing"), row.getString("observations"), minutes(row, "wait_minutes"));
    }

    /** TIMESTAMPDIFF 与 SUM 的 JDBC 数值类型不同，保留 SQL NULL，避免原始类型默认零值。 */
    private static Long minutes(ResultSet row, String column) throws SQLException {
        var value = row.getBigDecimal(column);
        return value == null ? null : value.longValueExact();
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
                SELECT o.id, o.order_no, o.status, COALESCE(o.machine_name,o.machine_code) AS machine_name,
                       o.machine_code, o.product_model AS title, o.process_name AS subtitle,
                       0 AS urgent, o.preparation_status = 'UNFINISHED' AS preparation_incomplete,
                       first_dispatch.assignee_id, first_dispatch.assignee_snapshot,
                       COALESCE(o.first_dispatched_at, o.created_time) AS attribution,
                       o.first_dispatched_at IS NOT NULL AND o.status <> 'VOIDED' AS valid,
                       o.first_dispatched_at IS NOT NULL AS dispatched, o.status = 'QUALIFIED' AS finished, o.status = 'VOIDED' AS voided,
                       o.first_dispatched_at IS NULL AND o.status = 'PENDING_PREP' AS preparing,
                       COALESCE(o.rework_count,0) AS reworks,
                       (SELECT COUNT(*) FROM debug_feedback f WHERE f.order_no = o.order_no) AS feedbacks,
                       NULL AS response_minutes, NULL AS repair_minutes, NULL AS cycle_minutes,
                       NULL AS anomaly, NULL AS missing, NULL AS observations,
                       NULL AS on_time, NULL AS first_fix, NULL AS wait_minutes
                FROM debug_order o
                LEFT JOIN debug_dispatch first_dispatch
                    ON first_dispatch.order_no = o.order_no AND first_dispatch.dispatch_no = 1
                """;
    }

    /**
     * 到岗和完工只读轮次上固化的首张有效照片时间，补拍不增加轮数。
     * 在办单累计已完有效轮次，成功单仍要求全部轮次完整。每轮先取整分钟再累加，
     * 不扣减待料。明细保留零分钟，是否计入均值和样本数由下钻条件统一判断。
     */
    private static String repairRows() {
        return """
                SELECT o.id, o.repair_no AS order_no, o.status,
                       COALESCE(o.machine_code,o.station,o.object_code) AS machine_code,
                       COALESCE(o.machine_code,o.object_name) AS title,
                       CONCAT_WS(' · ',o.fault_type,IF(o.object_type='FIXTURE','检具','设备'),
                                 LEFT(o.fault_description,14)) AS subtitle,
                       o.urgency = 'URGENT' AS urgent, 0 AS preparation_incomplete,
                       COALESCE(o.machine_name,o.object_name,o.machine_code) AS machine_name,
                       o.dispatched_at AS attribution, o.assignee_id, o.assignee_snapshot,
                       o.status <> 'VOIDED' AS valid, 1 AS dispatched, o.status = 'SUCCESS' AS finished,
                       o.status = 'VOIDED' AS voided, 0 AS preparing,
                       COALESCE(o.rework_count,0) AS reworks, 0 AS feedbacks,
                       o.done_at <= o.expected_at AS on_time,
                       o.current_round_no = 1 AND o.rework_count = 0 AND o.correction_count = 0 AS first_fix,
                       %s AS wait_minutes,
                       CASE WHEN o.accepted_at <= first_round.started_at
                            THEN TIMESTAMPDIFF(MINUTE,o.accepted_at,first_round.started_at) END AS response_minutes,
                       (SELECT CASE WHEN o.status <> 'SUCCESS' OR (
                                        COUNT(*) = o.current_round_no
                                        AND COUNT(IF(r.started_at <= r.finished_at
                                            AND r.round_no BETWEEN 1 AND o.current_round_no,1,NULL)) = COUNT(*))
                                    THEN SUM(CASE WHEN r.started_at <= r.finished_at
                                                  AND r.round_no BETWEEN 1 AND o.current_round_no
                                             THEN TIMESTAMPDIFF(MINUTE,r.started_at,r.finished_at) END)
                               END
                        FROM repair_round r WHERE r.repair_no = o.repair_no) AS repair_minutes,
                       CASE WHEN o.status = 'SUCCESS' AND o.dispatched_at <= o.done_at
                            THEN TIMESTAMPDIFF(MINUTE,o.dispatched_at,o.done_at) END AS cycle_minutes,
                       CASE WHEN o.downtime_start <= o.downtime_end
                            THEN TIMESTAMPDIFF(MINUTE,o.downtime_start,o.downtime_end) END AS downtime_minutes,
                       NULLIF(CONCAT_WS('、',
                           IF(o.dispatched_at > o.accepted_at,'报修与接单',NULL),
                           IF(o.accepted_at > first_round.started_at,'响应',NULL),
                           IF(EXISTS (SELECT 1 FROM repair_round r WHERE r.repair_no = o.repair_no
                               AND r.started_at > r.finished_at),'维修工时',NULL),
                           IF(EXISTS (SELECT 1 FROM repair_round r WHERE r.repair_no = o.repair_no
                               AND (r.finished_at > r.confirm_requested_at OR r.confirm_requested_at > r.confirm_at
                                   OR r.finished_at > r.confirm_at)),'完工与验收',NULL),
                           IF(EXISTS (SELECT 1 FROM repair_wait_record w WHERE w.repair_no = o.repair_no
                               AND w.started_at > w.ended_at),'待料',NULL),
                           IF(o.downtime_start > o.downtime_end,'停机',NULL),
                           IF(o.status = 'SUCCESS' AND o.dispatched_at > o.done_at,'修复周期',NULL)), '') AS anomaly,
                       CASE WHEN o.status = 'SUCCESS' THEN NULLIF(CONCAT_WS('、',
                           IF(o.accepted_at IS NULL OR first_round.started_at IS NULL,'响应',NULL),
                           IF((SELECT COUNT(*) FROM repair_round r WHERE r.repair_no = o.repair_no
                               AND r.round_no BETWEEN 1 AND o.current_round_no
                               AND r.started_at IS NOT NULL AND r.finished_at IS NOT NULL) <> o.current_round_no,
                               '维修工时',NULL),
                           IF(o.done_at IS NULL,'修复周期',NULL)), '') END AS missing,
                       NULLIF(CONCAT_WS('、',
                           IF((o.downtime_start IS NULL) <> (o.downtime_end IS NULL),'停机起止不完整',NULL),
                           IF(EXISTS (SELECT 1 FROM repair_round r WHERE r.repair_no = o.repair_no
                               AND r.round_no NOT BETWEEN 1 AND o.current_round_no),'维修轮次超出范围',NULL),
                           IF(o.status NOT IN ('SUCCESS','VOIDED') AND EXISTS (
                               SELECT 1 FROM repair_round r WHERE r.repair_no = o.repair_no
                                 AND r.round_no = o.current_round_no AND r.finished_at IS NULL
                                 AND r.started_at > :queriedAt),'到岗晚于查询时间',NULL),
                           IF(o.status <> 'SUCCESS' AND EXISTS (
                               SELECT 1 FROM repair_round r WHERE r.repair_no = o.repair_no
                                 AND (r.started_at IS NULL OR r.finished_at IS NULL)
                                 AND (r.finished_at IS NOT NULL OR r.confirm_at IS NOT NULL
                                     OR r.round_no < o.current_round_no)),'已结轮次工时起止不完整',NULL),
                           IF(EXISTS (SELECT 1 FROM repair_wait_record w WHERE w.repair_no = o.repair_no
                               AND w.ended_at IS NULL AND (o.status IN ('SUCCESS','VOIDED')
                                   OR w.started_at > :queriedAt)),'待料未关闭或开始晚于查询时间',NULL)), '') AS observations
                FROM repair_order o
                LEFT JOIN repair_round first_round ON first_round.repair_no = o.repair_no AND first_round.round_no = 1
                """.formatted(waitMinutes());
    }

    /**
     * 与 Web 相同，按单合并已结束的待料区间。按开始时间、主键依次取每段超出此前最晚终点的部分，
     * 覆盖和嵌套段不重复计时。先累计秒数再取整分钟，无有效区间保留 NULL。
     */
    private static String waitMinutes() {
        return """
                (SELECT FLOOR(SUM(GREATEST(0,TIMESTAMPDIFF(SECOND,
                         GREATEST(w.started_at,COALESCE((
                             SELECT MAX(prev.ended_at) FROM repair_wait_record prev
                             WHERE prev.repair_no = w.repair_no AND prev.ended_at >= prev.started_at
                               AND (prev.started_at < w.started_at OR (prev.started_at = w.started_at AND prev.id < w.id))
                         ),w.started_at)),w.ended_at))) / 60)
                 FROM repair_wait_record w
                 WHERE w.repair_no = o.repair_no AND w.ended_at >= w.started_at)
                """;
    }

}
