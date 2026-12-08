package com.scxd.gig.organization.repository;

import com.scxd.gig.organization.entity.Machine;
import com.scxd.gig.organization.enums.AssetStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * 机台台账仓储。
 */
public interface MachineRepository extends JpaRepository<Machine, Long> {

    List<Machine> findByWorkshopIdOrderByIdAsc(Long workshopId);

    List<Machine> findByWorkshopIdAndStatusOrderByIdAsc(Long workshopId, AssetStatus status);

    List<Machine> findByWorkshopIdAndLineIdOrderByIdAsc(Long workshopId, Long lineId);

    Optional<Machine> findByWorkshopIdAndCode(Long workshopId, String code);

    boolean existsByWorkshopIdAndCode(Long workshopId, String code);
}
