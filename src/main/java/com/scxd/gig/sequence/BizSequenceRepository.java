package com.scxd.gig.sequence;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface BizSequenceRepository extends JpaRepository<BizSequence, String> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from BizSequence s where s.seqName = :seqName")
    Optional<BizSequence> findForUpdate(@Param("seqName") String seqName);
}
