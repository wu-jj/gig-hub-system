package com.scxd.gig.catalog.repository;

import com.scxd.gig.catalog.entity.ProductProcess;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * 产品可用工序关联仓储。
 */
public interface ProductProcessRepository extends JpaRepository<ProductProcess, Long> {

    List<ProductProcess> findByProductIdOrderByProcessIdAsc(Long productId);

    List<ProductProcess> findByProductIdInOrderByProductIdAscProcessIdAsc(List<Long> productIds);

    boolean existsByProductIdAndProcessId(Long productId, Long processId);

    void deleteByProductId(Long productId);
}
