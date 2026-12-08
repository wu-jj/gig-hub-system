package com.scxd.gig.catalog.repository;

import com.scxd.gig.catalog.entity.FaultType;
import com.scxd.gig.organization.enums.AssetStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * 故障分类仓储。
 */
public interface FaultTypeRepository extends JpaRepository<FaultType, Long> {

    List<FaultType> findAllByOrderByIdAsc();

    List<FaultType> findByStatusOrderByIdAsc(AssetStatus status);

    Optional<FaultType> findByCode(String code);

    boolean existsByCode(String code);
}
