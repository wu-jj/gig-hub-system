package com.scxd.gig.audit.enums;

import com.scxd.gig.exception.ServiceException;

/**
 * 审计事件所属业务域。
 * 与 biz_event.business_type 取值一一对应。
 */
public enum AuditBusinessType {

    /**
     * 调试单：保存、派发、接单、反馈、送检、作废、纠错
     */
    DEBUG,

    /**
     * 维修单：报修派工、接单、到岗完工、请求确认、主任确认、作废、待料
     */
    REPAIR,

    /**
     * 检验：领取待检、出具结论
     */
    INSPECTION,

    /**
     * 派前准备确认
     */
    PREP,

    /**
     * 采购：申请、审批、采购、到货、领用
     */
    PURCHASE,

    /**
     * 附件与照片：上传、补拍
     */
    ATTACHMENT,

    /**
     * 账号与基础资料维护
     */
    ACCOUNT;

    /**
     * 外部传入的业务域文本转枚举，空白返回 null，未知取值直接拒绝。
     */
    public static AuditBusinessType of(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String normalized = value.trim();
        for (AuditBusinessType type : values()) {
            if (type.name().equalsIgnoreCase(normalized)) {
                return type;
            }
        }
        throw new ServiceException(String.format("未知的业务域【%s】", value));
    }
}
