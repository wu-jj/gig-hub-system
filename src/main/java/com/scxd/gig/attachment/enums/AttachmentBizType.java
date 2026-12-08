package com.scxd.gig.attachment.enums;

import com.scxd.gig.exception.ServiceException;

/**
 * 附件所属业务类型。
 * 与 attachment.biz_type 取值一一对应。
 */
public enum AttachmentBizType {

    /**
     * 调试单：工位照、产品照、检验佐证
     */
    DEBUG,

    /**
     * 维修单：故障照、到岗照、完工照、主任确认照
     */
    REPAIR,

    /**
     * 采购版本单：申请佐证、到货凭证
     */
    PURCHASE,

    /**
     * 调试现场准备不足反馈
     */
    FEEDBACK;

    public static AttachmentBizType of(String value) {
        if (value == null || value.isBlank()) {
            throw new ServiceException("业务类型不能为空");
        }
        String normalized = value.trim();
        for (AttachmentBizType type : values()) {
            if (type.name().equalsIgnoreCase(normalized)) {
                return type;
            }
        }
        throw new ServiceException(String.format("未知的附件业务类型【%s】", value));
    }
}
