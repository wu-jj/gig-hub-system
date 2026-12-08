package com.scxd.gig.debug.repository;

import com.scxd.gig.debug.entity.DebugPrepRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * 准备确认记录仓储。
 * append-only：只提供查询与新增，历史确认不修改、不删除。
 */
public interface DebugPrepRecordRepository extends JpaRepository<DebugPrepRecord, Long> {

    List<DebugPrepRecord> findByOrderNoOrderByConfirmedAtAscIdAsc(String orderNo);
}
