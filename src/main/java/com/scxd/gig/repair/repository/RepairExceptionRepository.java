package com.scxd.gig.repair.repository;

import com.scxd.gig.repair.entity.RepairException;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/** 维修异常仓储，同一时刻的事件按入库次序展示。 */
public interface RepairExceptionRepository extends JpaRepository<RepairException, Long> {

    List<RepairException> findByRepairNoOrderByReportedAtAscIdAsc(String repairNo);
}
