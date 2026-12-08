package com.scxd.gig.organization.repository;

import com.scxd.gig.organization.entity.Factory;
import com.scxd.gig.organization.enums.AssetStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * 工厂仓储。
 */
public interface FactoryRepository extends JpaRepository<Factory, Long> {

    List<Factory> findAllByOrderByIdAsc();

    List<Factory> findByStatusOrderByIdAsc(AssetStatus status);

    Optional<Factory> findByCode(String code);

    boolean existsByCode(String code);
}
