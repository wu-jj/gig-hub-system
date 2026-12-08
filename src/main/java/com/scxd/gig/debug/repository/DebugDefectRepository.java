package com.scxd.gig.debug.repository;

import com.scxd.gig.debug.entity.DebugDefect;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * 不合格尺寸明细仓储。
 * append-only：只提供查询与新增，不提供修改或删除入口。
 */
public interface DebugDefectRepository extends JpaRepository<DebugDefect, Long> {

    List<DebugDefect> findByOrderNoAndRoundNoOrderBySeqAsc(String orderNo, Integer roundNo);

    List<DebugDefect> findByOrderNoOrderByRoundNoAscSeqAsc(String orderNo);
}
