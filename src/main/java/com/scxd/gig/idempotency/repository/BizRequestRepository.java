package com.scxd.gig.idempotency.repository;

import com.scxd.gig.idempotency.entity.BizRequest;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Optional;

/**
 * 写动作幂等登记仓储。
 */
public interface BizRequestRepository extends JpaRepository<BizRequest, Long> {

    Optional<BizRequest> findByRequestIdAndAction(String requestId, String action);

    boolean existsByRequestIdAndAction(String requestId, String action);

    /** 先占用幂等键，竞争事务由 MySQL 唯一键串行化。 */
    @Modifying
    @Query(value = """
            INSERT INTO biz_request (request_id, action, operator_id, created_time)
            VALUES (:requestId, :action, :operatorId, :createdTime)
            ON DUPLICATE KEY UPDATE id = id
            """, nativeQuery = true)
    void reserve(@Param("requestId") String requestId, @Param("action") String action,
                 @Param("operatorId") Long operatorId, @Param("createdTime") LocalDateTime createdTime);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT request FROM BizRequest request WHERE request.requestId = :requestId AND request.action = :action")
    Optional<BizRequest> findReserved(@Param("requestId") String requestId, @Param("action") String action);
}
