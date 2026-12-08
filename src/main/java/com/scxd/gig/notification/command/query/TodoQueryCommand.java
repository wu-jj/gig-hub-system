package com.scxd.gig.notification.command.query;

import java.time.LocalDateTime;

/**
 * 待办查询命令。
 * 只返回本人待办。
 *
 * @param type        待办类型
 * @param status      待办状态 PENDING/DONE/INVALID
 * @param bizType     业务域
 * @param bizNo       业务单号，精确匹配
 * @param createdFrom 生成时间起
 * @param createdTo   生成时间止
 */
public record TodoQueryCommand(
        String type,
        String status,
        String bizType,
        String bizNo,
        LocalDateTime createdFrom,
        LocalDateTime createdTo
) {
}
