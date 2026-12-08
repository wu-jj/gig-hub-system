package com.scxd.gig.purchase.repository;

import com.scxd.gig.purchase.entity.PurchaseItem;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

/**
 * 采购物品明细仓储。
 * 只提供查询与新增，不暴露任何修改或删除明细的方法：明细随版本一并固化。
 */
public interface PurchaseItemRepository extends JpaRepository<PurchaseItem, Long> {

    /**
     * 按行序返回某版本的全部物品明细。
     */
    List<PurchaseItem> findByPurchaseNoOrderBySeqAsc(String purchaseNo);

    /**
     * 批量按版本取明细，用于列表摘要，避免逐条查询。
     */
    List<PurchaseItem> findByPurchaseNoInOrderByPurchaseNoAscSeqAsc(Collection<String> purchaseNos);
}
