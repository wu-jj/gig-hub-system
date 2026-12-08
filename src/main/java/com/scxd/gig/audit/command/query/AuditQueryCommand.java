package com.scxd.gig.audit.command.query;

import java.time.LocalDateTime;

/**
 * 审计流水查询命令。
 * 仅超级管理员可用，按业务单号、操作人、动作与时间范围检索。
 *
 * @param businessType 业务域
 * @param businessNo   业务单号，精确匹配
 * @param action       动作标识，精确匹配
 * @param operatorId   操作人账号标识
 * @param occurredFrom 业务生效时间起
 * @param occurredTo   业务生效时间止
 */
public record AuditQueryCommand(
        String businessType,
        String businessNo,
        String action,
        Long operatorId,
        LocalDateTime occurredFrom,
        LocalDateTime occurredTo
) {
}
