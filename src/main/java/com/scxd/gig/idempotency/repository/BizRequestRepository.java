package com.scxd.gig.idempotency.repository;

import com.scxd.gig.idempotency.entity.BizRequest;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

/**
 * 写动作幂等登记仓储。
 */
public interface BizRequestRepository extends JpaRepository<BizRequest, Long> {

    Optional<BizRequest> findByRequestIdAndAction(String requestId, String action);

    boolean existsByRequestIdAndAction(String requestId, String action);
}
