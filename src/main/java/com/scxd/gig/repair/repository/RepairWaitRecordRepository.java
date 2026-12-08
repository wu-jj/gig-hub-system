package com.scxd.gig.repair.repository;

import com.scxd.gig.repair.entity.RepairWaitRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * 待料区间仓储。
 * 区间只追加与受控结束，不提供任何物理删除入口。
 */
public interface RepairWaitRecordRepository extends JpaRepository<RepairWaitRecord, Long> {

    List<RepairWaitRecord> findByRepairNoOrderByStartedAtAscIdAsc(String repairNo);

    List<RepairWaitRecord> findByRepairNoAndEndedAtIsNullOrderByStartedAtAscIdAsc(String repairNo);

    /**
     * 某采购版本关联的未结束区间，用于领用时只结束本版本开启的等待。
     */
    List<RepairWaitRecord> findByPurchaseNoAndEndedAtIsNullOrderByStartedAtAscIdAsc(String purchaseNo);
}
