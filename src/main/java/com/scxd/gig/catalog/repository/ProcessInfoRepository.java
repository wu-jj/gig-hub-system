package com.scxd.gig.catalog.repository;

import com.scxd.gig.catalog.entity.ProcessInfo;
import com.scxd.gig.organization.enums.AssetStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * 工序仓储。
 */
public interface ProcessInfoRepository extends JpaRepository<ProcessInfo, Long> {

    List<ProcessInfo> findAllByOrderByIdAsc();

    List<ProcessInfo> findByStatusOrderByIdAsc(AssetStatus status);

    Optional<ProcessInfo> findByCode(String code);

    boolean existsByCode(String code);
}
