package com.scxd.gig.repair.access;

/**
 * 维修单与采购的联动守卫。
 *
 * <p>由采购模块实现：维修单作废前确认不存在未处置采购，避免遗留物料。
 * 采购模块未接入时不阻塞维修线自身流程。</p>
 */
public interface RepairPurchaseGuard {

    /** 维修详情只需知道作废是否受阻，不返回采购单号。 */
    boolean hasOpenPurchase(String repairNo);

    /**
     * 校验指定维修单下不存在未处置采购（待审批、已批准、采购中、已到货）。
     * 存在时抛出业务冲突异常，处置规则见需求待确认项 Q-09。
     *
     * @param repairNo 维修单号
     */
    void requireNoOpenPurchase(String repairNo);
}
