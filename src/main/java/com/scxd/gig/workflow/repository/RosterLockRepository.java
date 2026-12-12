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

    /**
     * 仅用于规则保存事务的只读预检之后。清除预读的账号、角色、车间和汇报关系，
     * 以便等待车间锁后按最新已提交数据复核。调用前不得有尚未提交的业务改动。
     */
    public Workshop lockForRule(Long workshopId) {
        entityManager.clear();
        return lock(workshopId);
    }

    public Workshop lock(Long workshopId) {
        return entityManager.find(Workshop.class, workshopId, LockModeType.PESSIMISTIC_WRITE);
    }
}
