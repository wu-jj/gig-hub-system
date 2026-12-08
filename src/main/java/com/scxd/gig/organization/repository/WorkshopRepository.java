package com.scxd.gig.organization.repository;

import com.scxd.gig.organization.entity.Workshop;
import com.scxd.gig.organization.enums.AssetStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * 车间仓储。
 */
public interface WorkshopRepository extends JpaRepository<Workshop, Long> {

    List<Workshop> findByFactoryIdOrderByIdAsc(Long factoryId);

    List<Workshop> findByFactoryIdAndStatusOrderByIdAsc(Long factoryId, AssetStatus status);

    Optional<Workshop> findByFactoryIdAndCode(Long factoryId, String code);

    boolean existsByFactoryIdAndCode(Long factoryId, String code);
}
