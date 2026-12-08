package com.scxd.gig.repair.repository;

import com.scxd.gig.repair.entity.RepairRound;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * 维修轮次仓储。
 * 轮次只追加不覆盖，不提供任何物理删除入口。
 */
public interface RepairRoundRepository extends JpaRepository<RepairRound, Long> {

    Optional<RepairRound> findByRepairNoAndRoundNo(String repairNo, Integer roundNo);

    List<RepairRound> findByRepairNoOrderByRoundNoAsc(String repairNo);
}
