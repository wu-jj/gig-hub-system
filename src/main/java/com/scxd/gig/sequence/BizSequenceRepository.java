package com.scxd.gig.sequence;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.Optional;

public interface BizSequenceRepository extends JpaRepository<BizSequence, String> {

    /** 并发首次使用时由主键决定唯一行，避免先锁空记录再同时插入造成死锁。 */
    @Modifying
    @Query(value = """
            INSERT INTO biz_sequence(seq_name, current_value) VALUES (:name, 0)
            ON DUPLICATE KEY UPDATE current_value = current_value
            """, nativeQuery = true)
    void ensureRow(@Param("name") String name);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from BizSequence s where s.seqName = :seqName")
    Optional<BizSequence> findForUpdate(@Param("seqName") String seqName);

    /** 先按当天前缀收敛到两张主表的单号索引，再比较数字尾号，兼容超过三位的流水。 */
    @Query(value = """
            SELECT COALESCE(MAX(n), 0) FROM (
                SELECT MAX(CAST(SUBSTRING_INDEX(order_no, '-', -1) AS UNSIGNED)) AS n
                FROM debug_order WHERE order_no LIKE :pattern AND order_no REGEXP '^WO-[0-9]{8}-[0-9]+$'
                UNION ALL
                SELECT MAX(CAST(SUBSTRING_INDEX(repair_no, '-', -1) AS UNSIGNED)) AS n
                FROM repair_order WHERE repair_no LIKE :pattern AND repair_no REGEXP '^WO-[0-9]{8}-[0-9]+$'
            ) issued
            """, nativeQuery = true)
    BigDecimal maximumOrderNumber(@Param("pattern") String pattern);
}
