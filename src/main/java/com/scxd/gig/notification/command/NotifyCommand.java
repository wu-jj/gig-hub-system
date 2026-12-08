package com.scxd.gig.notification.command;

import com.scxd.gig.audit.enums.AuditBusinessType;
import com.scxd.gig.notification.enums.MessageType;
import lombok.Builder;

import java.util.List;

/**
 * 站内消息登记命令。
 * 由业务动作在成功提交后调用，与业务动作处于同一事务：
 * 业务回滚时消息一并回滚，不会出现「业务未成但已通知」的假结果。
 *
 * @param eventNo      来源事件流水，同事件同接收人同类型只生成一条消息
 * @param recipientIds 接收账号标识集合
 * @param type         消息类型
 * @param title        标题，包含必要单号与业务摘要
 * @param summary      摘要
 * @param bizType      跳转业务域
 * @param bizNo        跳转业务单号
 * @param roundNo      跳转轮次
 * @param version      跳转采购版本
 */
@Builder
public record NotifyCommand(
        String eventNo,
        List<Long> recipientIds,
        MessageType type,
        String title,
        String summary,
        AuditBusinessType bizType,
        String bizNo,
        Integer roundNo,
        Integer version
) {
}
