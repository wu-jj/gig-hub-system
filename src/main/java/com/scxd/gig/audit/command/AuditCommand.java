package com.scxd.gig.audit.command;

import com.scxd.gig.audit.enums.AuditBusinessType;
import lombok.Builder;

import java.time.LocalDateTime;

/**
 * 审计事件登记命令。
 * 只描述「谁在什么时候对什么做了什么、状态如何变化」，不携带任何可覆盖历史的更新语义。
 *
 * @param businessType  业务域
 * @param businessNo    业务单号
 * @param action        动作标识，如 PUBLISH、ACCEPT、INSPECT
 * @param previousState 动作前状态
 * @param nextState     动作后状态
 * @param targetRecord  关联原记录，如被纠错的轮次、被补拍的原照片
 * @param reason        原因说明，作废、驳回、返工、纠错必填
 * @param detail        补充明细
 * @param newBizNo      动作产生的新单号或新轮次
 * @param requestId     客户端请求标识，与 biz_request 对应
 * @param onBehalfOfId 代记时被代理的人员标识
 * @param actionSource 办理来源，定时任务由服务端强制标记
 * @param occurredAt    业务生效时间，缺省取服务器确认时间
 */
@Builder
public record AuditCommand(
        AuditBusinessType businessType,
        String businessNo,
        String action,
        String previousState,
        String nextState,
        String targetRecord,
        String reason,
        String detail,
        String newBizNo,
        String requestId,
        LocalDateTime occurredAt,
        Long onBehalfOfId,
        String actionSource
) {
}
