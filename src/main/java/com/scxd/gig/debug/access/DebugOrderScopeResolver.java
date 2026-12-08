package com.scxd.gig.debug.access;

import com.scxd.gig.attachment.access.BizOrderScopeResolver;
import com.scxd.gig.attachment.enums.AttachmentBizType;
import com.scxd.gig.debug.entity.DebugFeedback;
import com.scxd.gig.debug.entity.DebugOrder;
import com.scxd.gig.debug.repository.DebugFeedbackRepository;
import com.scxd.gig.debug.repository.DebugOrderRepository;
import com.scxd.gig.exception.ServiceException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.Optional;

/**
 * 调试线单据归属解析器。
 * 调试单与现场反馈的附件授权都收敛到主单所属车间，
 * 保证附件直达与列表详情使用同一套车间隔离口径。
 */
@Component
@RequiredArgsConstructor
public class DebugOrderScopeResolver implements BizOrderScopeResolver {

    private final DebugOrderRepository debugOrderRepository;

    private final DebugFeedbackRepository debugFeedbackRepository;

    @Override
    public boolean supports(AttachmentBizType bizType) {
        return AttachmentBizType.DEBUG == bizType || AttachmentBizType.FEEDBACK == bizType;
    }

    @Override
    @Transactional(readOnly = true)
    public Long resolveWorkshopId(AttachmentBizType bizType, String bizNo) {
        if (!StringUtils.hasText(bizNo)) {
            throw new ServiceException("业务单号不能为空");
        }
        if (AttachmentBizType.FEEDBACK == bizType) {
            Optional<DebugFeedback> feedback = debugFeedbackRepository.findByFeedbackNo(bizNo.trim());
            if (feedback.isEmpty()) {
                throw new ServiceException("现场反馈不存在");
            }
            return requireOrder(feedback.get().getOrderNo()).getWorkshopId();
        }
        return requireOrder(bizNo.trim()).getWorkshopId();
    }

    private DebugOrder requireOrder(String orderNo) {
        return debugOrderRepository.findByOrderNo(orderNo)
                .orElseThrow(() -> new ServiceException("调试单不存在"));
    }
}
