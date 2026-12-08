package com.scxd.gig.debug.repository;

import com.scxd.gig.debug.entity.DebugDispatch;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * 派发批次仓储。
 * 批次不可变：只提供查询与新增，不提供覆盖或删除入口。
 */
public interface DebugDispatchRepository extends JpaRepository<DebugDispatch, Long> {

    List<DebugDispatch> findByOrderNoOrderByDispatchNoAsc(String orderNo);

    Optional<DebugDispatch> findByOrderNoAndDispatchNo(String orderNo, Integer dispatchNo);
}
