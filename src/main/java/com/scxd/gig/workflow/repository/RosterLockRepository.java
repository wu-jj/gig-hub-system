package com.scxd.gig.workflow.repository;

import com.scxd.gig.organization.entity.Workshop;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

/** 同车间的排班与上下级维护串行校验，防止并发插入交叠时间段。 */
@Repository
@RequiredArgsConstructor
public class RosterLockRepository {
    private final EntityManager entityManager;

    public Workshop lock(Long workshopId) {
        return entityManager.find(Workshop.class, workshopId, LockModeType.PESSIMISTIC_WRITE);
    }
}
