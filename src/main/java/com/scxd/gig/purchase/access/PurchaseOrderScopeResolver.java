package com.scxd.gig.purchase.access;

import com.scxd.gig.attachment.access.BizOrderScopeResolver;
import com.scxd.gig.attachment.enums.AttachmentBizType;
import com.scxd.gig.exception.ServiceException;
import com.scxd.gig.purchase.entity.PurchaseOrder;
import com.scxd.gig.purchase.repository.PurchaseOrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * 采购支线单据归属解析器。
 * 采购申请佐证与到货凭证都收敛到采购版本单所属车间，
 * 保证附件直达与列表详情使用同一套车间隔离口径。
 */
@Component
@RequiredArgsConstructor
public class PurchaseOrderScopeResolver implements BizOrderScopeResolver {

    private final PurchaseOrderRepository purchaseOrderRepository;

    @Override
    public boolean supports(AttachmentBizType bizType) {
        return AttachmentBizType.PURCHASE == bizType;
    }

    @Override
    @Transactional(readOnly = true)
    public Long resolveWorkshopId(AttachmentBizType bizType, String bizNo) {
        if (!StringUtils.hasText(bizNo)) {
            throw new ServiceException("业务单号不能为空");
        }
        PurchaseOrder order = purchaseOrderRepository.findByPurchaseNo(bizNo.trim())
                .orElseThrow(() -> new ServiceException("采购单不存在"));
        return order.getWorkshopId();
    }
}
