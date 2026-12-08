package com.scxd.gig.notification.command;

import com.scxd.gig.audit.enums.AuditBusinessType;
import com.scxd.gig.notification.enums.TodoType;

/**
 * 待办登记命令。
 * 同一负责人、同一类型、同一业务单号重复登记时返回既有待办，不产生重复项。
 *
 * @param ownerId 负责人账号标识
 * @param type    待办类型
 * @param bizType 业务域
 * @param bizNo   业务单号
 */
public record TodoCommand(
        Long ownerId,
        TodoType type,
        AuditBusinessType bizType,
        String bizNo
) {
}
