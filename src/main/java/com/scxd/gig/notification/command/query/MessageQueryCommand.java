package com.scxd.gig.notification.command.query;

import java.time.LocalDateTime;

/**
 * 站内消息查询命令。
 * 只返回本人接收范围内的消息。
 *
 * @param type        消息类型
 * @param read        是否已读，null 表示不限
 * @param bizNo       业务单号，精确匹配
 * @param createdFrom 生成时间起
 * @param createdTo   生成时间止
 */
public record MessageQueryCommand(
        String type,
        Boolean read,
        String bizNo,
        LocalDateTime createdFrom,
        LocalDateTime createdTo
) {
}
