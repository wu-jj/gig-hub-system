package com.scxd.gig.purchase.access;

import com.scxd.gig.exception.BusinessConflictException;
import com.scxd.gig.purchase.entity.PurchaseOrder;
import com.scxd.gig.purchase.enums.PurchaseOrderStatus;
import com.scxd.gig.purchase.repository.PurchaseOrderRepository;
import com.scxd.gig.repair.access.RepairPurchaseGuard;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

/**
 * 采购对维修线的联动守卫实现。
 *
 * <p>当前按需求待确认项 Q-09 的评审建议取保守口径：仍存在待审批、已批准、采购中或已到货采购时
 * 拒绝作废维修单，由甲方先完成授权处置；已驳回与已领用版本保留历史，不阻塞作废。
 * 最终处置规则确认后再按结论调整。</p>
 */
@Component
@RequiredArgsConstructor
public class PurchaseRepairGuard implements RepairPurchaseGuard {

    private static final List<PurchaseOrderStatus> OPEN_STATUSES = List.of(
            PurchaseOrderStatus.PENDING_APPROVAL,
            PurchaseOrderStatus.APPROVED,
            PurchaseOrderStatus.PROCURING,
            PurchaseOrderStatus.ARRIVED);

    private final PurchaseOrderRepository purchaseOrderRepository;

    private List<PurchaseOrder> openPurchases(String repairNo) {
        return purchaseOrderRepository.findByRepairNoAndStatusInOrderBySubmittedAtAscIdAsc(repairNo, OPEN_STATUSES);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean hasOpenPurchase(String repairNo) {
        return !openPurchases(repairNo).isEmpty();
    }

    @Override
    @Transactional(readOnly = true)
    public void requireNoOpenPurchase(String repairNo) {
        List<PurchaseOrder> open = openPurchases(repairNo);
        if (open.isEmpty()) {
            return;
        }
        String purchaseNos = open.stream()
                .map(PurchaseOrder::getPurchaseNo)
                .collect(Collectors.joining("、"));
        throw new BusinessConflictException(String.format(
                "存在未处置采购单【%s】，需先完成处置后再作废维修单，处置规则见需求待确认项 Q-09", purchaseNos));
    }
}
