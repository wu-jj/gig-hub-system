package com.scxd.gig.attachment.access;

import com.scxd.gig.attachment.enums.AttachmentBizType;

/**
 * 业务单据归属解析器。
 * 由各业务模块（调试、维修、采购）实现，用于附件上传与读取时确认单据所属车间，
 * 从而复用同一套车间隔离口径；未接入的业务类型默认拒绝，不做兜底放行。
 */
public interface BizOrderScopeResolver {

    /**
     * 是否支持该业务类型。
     */
    boolean supports(AttachmentBizType bizType);

    /**
     * 解析单据所属车间。
     * 单据不存在、已作废或不属于当前可访问范围时抛出业务异常。
     */
    Long resolveWorkshopId(AttachmentBizType bizType, String bizNo);
}
