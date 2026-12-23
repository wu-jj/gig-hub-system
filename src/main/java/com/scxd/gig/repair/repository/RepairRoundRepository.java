package com.scxd.gig.repair.repository;

import com.scxd.gig.repair.entity.RepairRound;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import java.util.List;
import java.util.Optional;

/**
 * 维修轮次仓储。
 * 轮次只追加不覆盖，不提供任何物理删除入口。
 */
public interface RepairRoundRepository extends JpaRepository<RepairRound, Long> {

    Optional<RepairRound> findByRepairNoAndRoundNo(String repairNo, Integer roundNo);

    /** 照片并发上传时，在主单锁之后读取最新轮次，不能用上传预检时的快照覆盖首次计时。 */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<RepairRound> findForUpdateByRepairNoAndRoundNo(String repairNo, Integer roundNo);

    List<RepairRound> findByRepairNoOrderByRoundNoAsc(String repairNo);
}
