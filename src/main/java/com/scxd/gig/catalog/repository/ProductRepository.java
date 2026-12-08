package com.scxd.gig.catalog.repository;

import com.scxd.gig.catalog.entity.Product;
import com.scxd.gig.organization.enums.AssetStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * 调试产品仓储。
 */
public interface ProductRepository extends JpaRepository<Product, Long> {

    List<Product> findAllByOrderByIdAsc();

    List<Product> findByStatusOrderByIdAsc(AssetStatus status);

    Optional<Product> findByCode(String code);

    boolean existsByCode(String code);
}
