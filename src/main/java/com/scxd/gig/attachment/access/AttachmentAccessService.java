package com.scxd.gig.attachment.access;

import com.scxd.gig.attachment.enums.AttachmentBizType;
import com.scxd.gig.exception.ForbiddenException;
import com.scxd.gig.security.authorization.OperatorContext;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 附件授权服务。
 * 附件直达同样要做车间隔离：上传与读取都必须先确认单据归属，
 * 读取以业务单据可见性为准，上传仍校验本车间归属和各阶段办理权。
 */
@Service
@Transactional(readOnly = true)
public class AttachmentAccessService {

    private final List<BizOrderScopeResolver> resolvers;

    public AttachmentAccessService(ObjectProvider<BizOrderScopeResolver> resolverProvider) {
        this.resolvers = resolverProvider.orderedStream().toList();
    }

    /**
     * 校验当前操作者是否有权在该业务单据下上传附件。
     */
    public void requireScope(OperatorContext operator, AttachmentBizType bizType, String bizNo) {
        Long workshopId = resolverFor(bizType).resolveWorkshopId(bizType, bizNo);
        if (operator.isAdmin()) {
            return;
        }
        if (null == operator.workshopId()) {
            throw new ForbiddenException("当前账号未归属车间，无权访问该业务的附件");
        }
        if (!operator.workshopId().equals(workshopId)) {
            throw new ForbiddenException("无权访问其他车间的附件");
        }
    }

    /** 仅用于列表、预览和下载，不把跨车间审批权扩展为上传权。 */
    public void requireReadable(OperatorContext operator, AttachmentBizType bizType, String bizNo) {
        if (!resolverFor(bizType).readable(operator, bizType, bizNo)) {
            throw new ForbiddenException("无权查看该单据的附件");
        }
    }

    private BizOrderScopeResolver resolverFor(AttachmentBizType bizType) {
        for (BizOrderScopeResolver resolver : resolvers) {
            if (resolver.supports(bizType)) {
                return resolver;
            }
        }
        throw new ForbiddenException("该业务类型尚未接入附件授权，无法确认单据归属");
    }
}
