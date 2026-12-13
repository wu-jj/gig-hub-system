package com.scxd.gig.repair.repository;

import com.scxd.gig.repair.entity.RepairAssignment;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

/** 按单查询历次派工，包括已结束的主修与协作批次。 */
public interface RepairAssignmentRepository extends JpaRepository<RepairAssignment, Long> {

    List<RepairAssignment> findByRepairNoOrderByAssignmentNoAsc(String repairNo);

    /** 人员异动仅定位待审批的跨车间邀请，不改动已批准和历史批次。按单号固定加锁顺序。 */
    @Query("""
            select distinct a.repairNo from RepairAssignment a
            where a.employeeId = :employeeId and a.participantRole = 'HELPER' and a.status = 'WAIT_APPROVAL'
            order by a.repairNo
            """)
    List<String> pendingApprovalOrders(Long employeeId);

    /** 取得主单锁后再读最新邀请，避免撤销并发操作中已经批准或结束的批次。 */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select a from RepairAssignment a where a.repairNo = :no and a.employeeId = :employeeId
            and a.participantRole = 'HELPER' and a.status = 'WAIT_APPROVAL'
            """)
    List<RepairAssignment> lockPendingApprovals(String no, Long employeeId);
}
