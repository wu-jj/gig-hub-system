package com.scxd.gig.repair.access;

import com.scxd.gig.attachment.access.BizOrderScopeResolver;
import com.scxd.gig.attachment.enums.AttachmentBizType;
import com.scxd.gig.exception.ServiceException;
import com.scxd.gig.repair.entity.RepairOrder;
import com.scxd.gig.repair.repository.RepairOrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * 维修线单据归属解析器。
 * 维修单的故障照、到岗照、完工照与主任确认照都收敛到主单所属车间，
 * 保证附件直达与列表详情使用同一套车间隔离口径。
 */
@Component
@RequiredArgsConstructor
public class RepairOrderScopeResolver implements BizOrderScopeResolver {

    private final RepairOrderRepository repairOrderRepository;

    @Override
    public boolean supports(AttachmentBizType bizType) {
        return AttachmentBizType.REPAIR == bizType;
    }

    @Override
    @Transactional(readOnly = true)
    public Long resolveWorkshopId(AttachmentBizType bizType, String bizNo) {
        if (!StringUtils.hasText(bizNo)) {
            throw new ServiceException("业务单号不能为空");
        }
        RepairOrder order = repairOrderRepository.findByRepairNo(bizNo.trim())
                .orElseThrow(() -> new ServiceException("维修单不存在"));
        return order.getWorkshopId();
    }
}
