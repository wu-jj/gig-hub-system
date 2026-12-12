package com.scxd.gig.workflow.repository;

import com.scxd.gig.debug.entity.DebugOrder;
import com.scxd.gig.debug.entity.DebugRound;
import com.scxd.gig.notification.entity.BizTodo;
import com.scxd.gig.purchase.entity.PurchaseOrder;
import com.scxd.gig.repair.entity.RepairAssignment;
import com.scxd.gig.repair.entity.RepairException;
import com.scxd.gig.repair.entity.RepairOrder;
import com.scxd.gig.workflow.entity.EmployeeShiftSchedule;
import com.scxd.gig.workflow.entity.WorkflowDeadline;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

/** 先限定工厂及车间，再用在办单号批量关联。人员只投影展示字段，避免加载账号与权限图。 */
public interface WorkflowMonitorRepository extends Repository<RepairOrder, Long> {
    interface Member {
        Long getUserId();
        String getLabel();
        Integer getRoleId();
    }

    @Query("""
            select u.id as userId, coalesce(nullif(trim(u.displayName),''),nullif(trim(u.nickname),''),u.username) as label,
                   r.roleId as roleId from UserInfo u join u.roles r
            where u.factoryId = :factory and u.workshopId = :shop and u.enabled = true
              and (u.deleted is null or u.deleted = false) order by u.id, r.roleId
            """)
    List<Member> members(Long factory, Long shop);

    interface Contact {
        Long getUserId();
        Long getWorkshopId();
        String getLabel();
    }

    @Query("""
            select u.id as userId, u.workshopId as workshopId,
                   coalesce(nullif(trim(u.displayName),''),nullif(trim(u.nickname),''),u.username) as label
            from UserInfo u where u.factoryId = :factory and u.id in :ids and u.enabled = true
              and (u.deleted is null or u.deleted = false)
            """)
    List<Contact> contacts(Long factory, Collection<Long> ids);

    @Query("""
            select s from EmployeeShiftSchedule s where s.workshopId = :shop
              and s.startAt < :tomorrow and s.endAt > :today order by s.startAt, s.id
            """)
    List<EmployeeShiftSchedule> shifts(Long shop, LocalDateTime today, LocalDateTime tomorrow);

    @Query("""
            select o from RepairOrder o where o.factoryId = :factory and o.workshopId = :shop
              and o.status not in (SUCCESS, VOIDED) order by o.id
            """)
    List<RepairOrder> repairs(Long factory, Long shop);

    @Query("""
            select a from RepairAssignment a, RepairOrder o where o.repairNo = a.repairNo
              and a.repairNo in :numbers and (a.roundNo = o.currentRoundNo
              or (o.status = WAIT_HANDOVER and a.roundNo = o.currentRoundNo - 1)) order by a.id desc
            """)
    List<RepairAssignment> assignments(Collection<String> numbers);

    @Query("select e from RepairException e where e.repairNo in :numbers and e.status = 'OPEN' order by e.id desc")
    List<RepairException> problems(Collection<String> numbers);

    @Query("""
            select d from WorkflowDeadline d where d.bizType = 'REPAIR' and d.bizNo in :numbers
              and d.status in ('PENDING','DONE')
              and d.taskType in ('RECEIPT_TIMEOUT','CONFIRM_TIMEOUT','EXCEPTION_TIMEOUT','MISSING_SHIFT')
            """)
    List<WorkflowDeadline> timers(Collection<String> numbers);

    /** 本车间人员支援外单，只取人员和承接状态，不读取外单内容。 */
    interface Support {
        Long getUserId();
        String getState();
    }

    @Query("""
            select distinct a.employeeId as userId, a.status as state from RepairAssignment a, RepairOrder o
            where a.employeeId in :members and a.participantRole = 'HELPER' and a.status in ('ACTIVE','PENDING')
              and a.endedAt is null and a.repairNo = o.repairNo and a.roundNo = o.currentRoundNo
              and o.factoryId = :factory and o.workshopId <> :shop and o.status not in (SUCCESS, VOIDED, WAIT_CONFIRM)
            """)
    List<Support> support(Long factory, Long shop, Collection<Long> members);

    /** 仅定位由本人审批、被借人员属于当前车间的外单，随后复用维修详情数据权限。 */
    @Query("""
            select e from RepairException e, RepairAssignment a, RepairOrder o, UserInfo u
            where e.status = 'OPEN' and e.handlerId = :operator and e.exceptionType = 'HELPER_APPROVAL'
              and e.assignmentId = a.id and a.status = 'WAIT_APPROVAL' and a.participantRole = 'HELPER'
              and e.repairNo = o.repairNo and a.repairNo = o.repairNo and a.roundNo = o.currentRoundNo
              and o.factoryId = :factory and o.workshopId <> :shop and o.status not in (SUCCESS, VOIDED)
              and u.id = a.employeeId and u.factoryId = :factory and u.workshopId = :shop
              and u.enabled = true and (u.deleted is null or u.deleted = false)
            """)
    List<RepairException> approvals(Long factory, Long shop, Long operator);

    @Query("""
            select o from DebugOrder o where o.factoryId = :factory and o.workshopId = :shop
              and o.status not in (QUALIFIED, VOIDED) order by o.id
            """)
    List<DebugOrder> debugOrders(Long factory, Long shop);

    /** 准备不足后可在原轮次重新派单。领取关系按送检轮次定位，不能要求首派批次仍等于最新派次。 */
    @Query("""
            select r from DebugRound r, DebugOrder o where r.orderNo = o.orderNo and r.orderNo in :numbers
              and r.roundNo = o.currentRoundNo and r.submittedAt is not null and r.inspectedAt is null
            """)
    List<DebugRound> inspections(Collection<String> numbers);

    @Query("select distinct d.orderNo from DebugDispatch d where d.orderNo in :numbers and d.assigneeId = :operator")
    List<String> dispatched(Collection<String> numbers, Long operator);

    @Query("""
            select p from PurchaseOrder p where p.factoryId = :factory and p.workshopId = :shop
              and p.status not in (REJECTED, RECEIVED) order by p.id
            """)
    List<PurchaseOrder> purchases(Long factory, Long shop);

    @Query("""
            select t from BizTodo t where t.status = PENDING and t.bizNo in :numbers
              and t.type in (DEBUG_PREP, DEBUG_FEEDBACK_HANDLE, DEBUG_INSPECT_CLAIM, PURCHASE_APPROVAL)
            """)
    List<BizTodo> todos(Collection<String> numbers);
}
