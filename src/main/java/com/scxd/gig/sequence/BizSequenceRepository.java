package com.scxd.gig.sequence;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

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
}
