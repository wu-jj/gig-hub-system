package com.scxd.gig.sequence;

import java.util.Arrays;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * 不随日期重置的业务编号。枚举名沿用原有 Redis 和数据库键名。
 * 首次启用时对照历史编号的数字部分，兼容六位以上流水及同一操作号的多处引用。
 */
enum GlobalSequence {

    OPERATION("OP", "biz_event.operation_no", "attachment.operation_no", "biz_message.event_no",
            "debug_prep_record.operation_no", "debug_dispatch.operation_no", "debug_feedback.operation_no",
            "debug_round.operation_no", "repair_round.operation_no", "repair_wait_record.operation_no"),
    MESSAGE("MSG", "biz_message.message_no"),
    TODO("TD", "biz_todo.todo_no"),
    ATTACHMENT("AT", "attachment.attachment_no"),
    PURCHASE_GROUP("PG", "purchase_order.group_no"),
    FEEDBACK("FB", "debug_feedback.feedback_no");

    private final String prefix;
    private final String maximumSql;

    GlobalSequence(String prefix, String... columns) {
        this.prefix = prefix;
        // 表、列和前缀只来自上方固定枚举。先分别聚合，避免把历史业务明细合并成临时大表。
        String maxima = Arrays.stream(columns).map(source -> {
            int dot = source.indexOf('.');
            String table = source.substring(0, dot);
            String column = source.substring(dot + 1);
            return "SELECT MAX(CAST(SUBSTRING(" + column + ", " + (prefix.length() + 2)
                    + ") AS UNSIGNED)) AS n FROM " + table + " WHERE " + column
                    + " REGEXP '^" + prefix + "-[0-9]+$'";
        }).collect(Collectors.joining(" UNION ALL "));
        this.maximumSql = "SELECT COALESCE(MAX(n), 0) FROM (" + maxima + ") AS issued";
    }

    String maximumSql() {
        return maximumSql;
    }

    String format(long number) {
        return String.format(Locale.ROOT, "%s-%06d", prefix, number);
    }
}
