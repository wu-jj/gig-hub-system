package com.scxd.gig.workflow.repository;

import com.scxd.gig.repair.entity.RepairAssignment;
import com.scxd.gig.workflow.entity.WorkflowDeadline;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/** 扫描只取主键与单号；办理时按主单、任务的固定顺序加锁。 */
public interface DeadlineRepository extends JpaRepository<WorkflowDeadline, Long> {

    interface Due {
        Long getId();
        String getBizNo();
    }

    @Query("""
            select d.id as id, d.bizNo as bizNo from WorkflowDeadline d
            where d.bizType = 'REPAIR' and d.status = 'PENDING' and d.triggerAt <= :now
            order by d.retryCount, d.triggerAt, d.id
            """)
    List<Due> due(LocalDateTime now, Pageable page);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from WorkflowDeadline d where d.id = :id")
    Optional<WorkflowDeadline> lockTask(Long id);

    /** 在维修主单锁内按派工判重。旧任务可能只做过负责人重查，须同时查到原单事件和站内消息。 */
    @Query("""
            select count(m) > 0 from BizEvent e join BizMessage m on m.eventNo = e.operationNo
            where e.businessType = com.scxd.gig.audit.enums.AuditBusinessType.REPAIR
            and e.businessNo = :no and e.action = 'MISSING_SHIFT' and e.targetRecord = :assignment
            and m.bizType = e.businessType and m.bizNo = e.businessNo
            and m.type = com.scxd.gig.notification.enums.MessageType.REPAIR_COORDINATE
            """)
    boolean hasShiftReminder(String no, String assignment);

    List<WorkflowDeadline> findByBizTypeAndBizNoAndStatus(String bizType, String bizNo, String status);

    List<WorkflowDeadline> findByBizTypeAndSourceIdAndStatus(String bizType, Long sourceId, String status);

    @Query("""
            select d from WorkflowDeadline d where d.bizType = 'REPAIR' and d.bizNo = :no
            and d.sourceId = :source and d.taskType = :type and d.recipientId = :recipient
            and d.escalationLevel = :level and d.triggerAt = :trigger
            """)
    Optional<WorkflowDeadline> existing(String no, Long source, String type, Long recipient,
                                        int level, LocalDateTime trigger);

    @Query("""
            select a from RepairAssignment a where a.scheduleId = :scheduleId
            and a.status in ('PENDING', 'ACTIVE') order by a.repairNo, a.id
            """)
    List<RepairAssignment> affected(Long scheduleId);

    /** 补排班只绑定本车间仍在办、从未绑定过班次的派工。 */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select a from RepairAssignment a where a.employeeId = :employeeId and a.scheduleId is null
            and a.status in ('PENDING', 'ACTIVE') and exists (
                select u.id from UserInfo u where u.id = a.employeeId
                and u.workshopId = :workshopId and u.enabled = true and (u.deleted is null or u.deleted = false))
            order by a.repairNo, a.id
            """)
    List<RepairAssignment> awaitingRoster(Long employeeId, Long workshopId);

    /** 加班单并非维修派工绑定的原班次，单独查询该人员可能被延时的在办派工。 */
    @Query("""
            select a from RepairAssignment a, EmployeeShiftSchedule s
            where a.scheduleId = s.id and s.workshopId = :workshopId and a.employeeId = :employeeId
            and s.endAt <= :start and a.status in ('PENDING', 'ACTIVE') order by a.repairNo, a.id
            """)
    List<RepairAssignment> beforeOvertime(Long employeeId, Long workshopId, LocalDateTime start);

    /** 已经通知过同一层级的经办人时，后续只检查汇报关系，不反复催促。 */
    boolean existsByBizTypeAndBizNoAndSourceIdAndTaskTypeAndRecipientIdAndEscalationLevelAndStatus(
            String bizType, String bizNo, Long sourceId, String type, Long recipientId, int level, String status);

    /** 没有有效经办人时只借用本单派出人标识登记重查任务，不向其授权或发送业务资料。 */
    @Query("select o.dispatchedBy from RepairOrder o where o.repairNo = :no")
    Optional<Long> dispatcher(String no);
}
