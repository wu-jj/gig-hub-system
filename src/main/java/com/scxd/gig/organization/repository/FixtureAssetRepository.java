package com.scxd.gig.organization.repository;

import com.scxd.gig.organization.entity.FixtureAsset;
import com.scxd.gig.organization.enums.AssetStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * 检具台账仓储。
 */
public interface FixtureAssetRepository extends JpaRepository<FixtureAsset, Long> {

    List<FixtureAsset> findByWorkshopIdOrderByIdAsc(Long workshopId);

    List<FixtureAsset> findByWorkshopIdAndStatusOrderByIdAsc(Long workshopId, AssetStatus status);

    Optional<FixtureAsset> findByWorkshopIdAndCode(Long workshopId, String code);

    boolean existsByWorkshopIdAndCode(Long workshopId, String code);
}
