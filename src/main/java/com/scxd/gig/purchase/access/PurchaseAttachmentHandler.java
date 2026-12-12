package com.scxd.gig.purchase.access;

import com.scxd.gig.attachment.access.AttachmentBizHandler;
import com.scxd.gig.attachment.command.AttachmentUploadCommand;
import com.scxd.gig.attachment.entity.Attachment;
import com.scxd.gig.attachment.enums.AttachmentBizType;
import com.scxd.gig.attachment.enums.AttachmentStage;
import com.scxd.gig.exception.BusinessConflictException;
import com.scxd.gig.exception.ForbiddenException;
import com.scxd.gig.exception.ServiceException;
import com.scxd.gig.purchase.entity.PurchaseOrder;
import com.scxd.gig.purchase.enums.PurchaseOrderStatus;
import com.scxd.gig.purchase.repository.PurchaseOrderRepository;
import com.scxd.gig.security.authorization.BizRole;
import com.scxd.gig.security.authorization.OperatorContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.Objects;

/**
 * 采购照片业务联动处理器。
 *
 * <p>申请佐证与到货凭证必须绑定当前采购版本：上传前校验版本号、状态与岗位，
 * 旧版本补传或阶段与当前状态不符时直接拒绝，不产生孤立文件。</p>
 *
 * <p>采购状态仍由显式业务动作推进：到货照上传本身不把采购单标记为已到货，
 * 必须由维修主管调用登记到货动作完成确认。</p>
 */
@Component
@RequiredArgsConstructor
public class PurchaseAttachmentHandler implements AttachmentBizHandler {

    private final PurchaseOrderRepository purchaseOrderRepository;

    @Override
    public boolean supports(AttachmentBizType bizType, AttachmentStage stage) {
        return AttachmentBizType.PURCHASE == bizType
                && (AttachmentStage.PURCHASE_EVIDENCE == stage || AttachmentStage.ARRIVED == stage);
    }

    @Override
    public void validate(AttachmentUploadCommand command, OperatorContext operator) {
        PurchaseOrder order = requireOrder(command.bizNo());
        if (null == command.purchaseVersion()) {
            throw new ServiceException("采购照片必须指定所属采购版本");
        }
        if (!Objects.equals(order.getVersion(), command.purchaseVersion())) {
            throw new BusinessConflictException("采购版本已变更，旧版本照片不能补传，请刷新后重试");
        }

        if (AttachmentStage.PURCHASE_EVIDENCE == AttachmentStage.of(command.stage())) {
            if (PurchaseOrderStatus.PENDING_APPROVAL != order.getStatus()) {
                throw new BusinessConflictException("仅待审批版本可上传采购申请佐证");
            }
            if (!Objects.equals(order.getCurrentReceiverId(), operator.userId())) {
                throw new ForbiddenException("只有当前领用责任人可以上传本版本采购申请佐证");
            }
            return;
        }
        if (PurchaseOrderStatus.PROCURING != order.getStatus()) {
            throw new BusinessConflictException("仅采购中版本可上传到货凭证");
        }
        if (!operator.has(BizRole.REPAIR_SUPERVISOR)) {
            throw new ForbiddenException("只有本车间维修主管可以上传到货凭证");
        }
    }

    /**
     * 采购状态由显式业务动作推进，照片确认后不追加状态变更，
     * 附件记录与审计已由附件服务统一登记。
     */
    @Override
    public void onConfirmed(Attachment attachment, OperatorContext operator) {
        // 采购状态推进交由 /purchase/arrive 动作完成，此处不做联动
    }

    private PurchaseOrder requireOrder(String purchaseNo) {
        if (!StringUtils.hasText(purchaseNo)) {
            throw new ServiceException("业务单号不能为空");
        }
        return purchaseOrderRepository.findByPurchaseNo(purchaseNo.trim())
                .orElseThrow(() -> new ServiceException("采购单不存在"));
    }
}
