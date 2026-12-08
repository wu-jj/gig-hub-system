package com.scxd.gig.organization.repository;

import com.scxd.gig.organization.entity.ProductionLine;
import com.scxd.gig.organization.enums.AssetStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * 产线仓储。
 */
public interface ProductionLineRepository extends JpaRepository<ProductionLine, Long> {

    List<ProductionLine> findByWorkshopIdOrderByIdAsc(Long workshopId);

    List<ProductionLine> findByWorkshopIdAndStatusOrderByIdAsc(Long workshopId, AssetStatus status);

    Optional<ProductionLine> findByWorkshopIdAndCode(Long workshopId, String code);

    boolean existsByWorkshopIdAndCode(Long workshopId, String code);
}
