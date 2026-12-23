package com.scxd.gig.repair.repository;

import com.scxd.gig.repair.command.query.RepairQueryCommand;
import com.scxd.gig.repair.command.query.RepairQueryCommand.PersonalScope;
import com.scxd.gig.repair.entity.RepairAssignment;
import com.scxd.gig.repair.entity.RepairOrder;
import com.scxd.gig.repair.enums.RepairObjectType;
import com.scxd.gig.repair.enums.RepairOrderStatus;
import com.scxd.gig.repair.enums.RepairUrgency;
import com.scxd.gig.util.SpecificationUtil;
import jakarta.persistence.LockModeType;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Set;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 维修单主单仓储。
 * 只提供查询与受控更新，不提供任何物理删除入口。
 */
public interface RepairOrderRepository extends JpaRepository<RepairOrder, Long>, JpaSpecificationExecutor<RepairOrder> {

    Optional<RepairOrder> findByRepairNo(String repairNo);

    /** 主任待确认卡片只读本人所在车间、尚未升级的在办验收单。 */
    interface ConfirmationDate {
        String getRepairNo();
        LocalDateTime getDispatchedAt();
    }

    @Query("""
            select o.repairNo as repairNo, o.dispatchedAt as dispatchedAt
            from RepairOrder o
            where o.factoryId = :factory and o.workshopId = :workshop
              and o.currentHandlerId = :owner and coalesce(o.escalationLevel, 0) = 0
              and o.status = com.scxd.gig.repair.enums.RepairOrderStatus.WAIT_CONFIRM
              and o.repairNo in :numbers
            """)
    List<ConfirmationDate> findConfirmationDates(@Param("factory") Long factory, @Param("workshop") Long workshop,
                                                 @Param("owner") Long owner, @Param("numbers") Set<String> numbers);

    /** 上传预检只读车间编号，避免在取得主单锁前把旧的派工状态放入持久化上下文。 */
    @Query("select o.workshopId from RepairOrder o where o.repairNo = :repairNo")
    Optional<Long> findWorkshopIdByRepairNo(@Param("repairNo") String repairNo);

    /** 同一工单的改派、协作审批、验收和定时交接按主单串行，再校验客户端业务版本。 */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from RepairOrder o where o.repairNo = :repairNo")
    Optional<RepairOrder> lockByRepairNo(@Param("repairNo") String repairNo);

    /**
     * 列表查询：先按车间与人员范围收敛，再叠加筛选条件。
     *
     * @param workshopId 车间范围，超级管理员为 null 表示全厂
     * @param assigneeId 强制归属的维修员，维修员本人查询时传入
     * @param command    筛选条件
     */
    default Specification<RepairOrder> toSpecification(Long workshopId, Long assigneeId, RepairQueryCommand command) {
        return toSpecification(workshopId, assigneeId, command, null);
    }

    /** 个人任务只取当前登录人的主修或协作，不改变显式主修筛选及外层数据权限。 */
    default Specification<RepairOrder> toSpecification(Long workshopId, Long assigneeId, RepairQueryCommand command,
                                                      Long currentUserId) {
        return (root, query, builder) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (null != workshopId) {
                predicates.add(builder.equal(root.get("workshopId"), workshopId));
            }
            if (null != assigneeId) {
                predicates.add(builder.equal(root.get("assigneeId"), assigneeId));
            }
            if (null != command) {
                if (command.personalScope() != null) {
                    predicates.add(currentUserId == null ? builder.disjunction()
                            : personal(root, query, builder, command.personalScope(), currentUserId));
                }
                if (StringUtils.hasText(command.status())) {
                    predicates.add(builder.equal(root.get("status"), RepairOrderStatus.of(command.status())));
                }
                if (Boolean.TRUE.equals(command.excludeWaitAccept())) {
                    predicates.add(builder.notEqual(root.get("status"), RepairOrderStatus.WAIT_ACCEPT));
                }
                if (StringUtils.hasText(command.objectType())) {
                    predicates.add(builder.equal(root.get("objectType"), RepairObjectType.of(command.objectType())));
                }
                if (null != command.machineId()) {
                    predicates.add(builder.equal(root.get("machineId"), command.machineId()));
                }
                if (null != command.fixtureAssetId()) {
                    predicates.add(builder.equal(root.get("fixtureAssetId"), command.fixtureAssetId()));
                }
                if (StringUtils.hasText(command.faultType())) {
                    predicates.add(builder.equal(root.get("faultType"), command.faultType().trim()));
                }
                if (null != command.assigneeId()) {
                    predicates.add(builder.equal(root.get("assigneeId"), command.assigneeId()));
                }
                if (StringUtils.hasText(command.urgency())) {
                    predicates.add(builder.equal(root.get("urgency"), RepairUrgency.of(command.urgency())));
                }
                SpecificationUtil.addKeywordPredicate(predicates, builder, root, command.keyword(),
                        "repairNo", "machineCode", "objectCode", "objectName", "faultDescription");
                addDateRange(predicates, builder, root, "dispatchedAt",
                        command.dispatchedFrom(), command.dispatchedTo());
            }
            return builder.and(predicates.toArray(new Predicate[0]));
        };
    }

    /** 主修按单据状态区分，协作只看本人的当前批次。存在多次邀请时每张工单仍只计一次。 */
    private static Predicate personal(Root<RepairOrder> root, CriteriaQuery<?> query, CriteriaBuilder builder,
                                      PersonalScope scope, Long userId) {
        Predicate main = builder.equal(root.get("assigneeId"), userId);
        var helpers = query.subquery(Long.class);
        var item = helpers.from(RepairAssignment.class);
        Predicate receipt = switch (scope) {
            case INBOX -> builder.equal(item.get("status"), "PENDING");
            case ASSIGNED -> builder.equal(item.get("status"), "ACTIVE");
            case GENERAL -> item.get("status").in("PENDING", "ACTIVE");
        };
        helpers.select(item.get("id")).where(
                builder.equal(item.get("repairNo"), root.get("repairNo")),
                builder.equal(item.get("roundNo"), root.get("currentRoundNo")),
                builder.equal(item.get("participantRole"), "HELPER"),
                builder.equal(item.get("employeeId"), userId), receipt);
        if (scope == PersonalScope.INBOX) {
            main = builder.and(main, builder.equal(root.get("status"), RepairOrderStatus.WAIT_ACCEPT));
        } else if (scope == PersonalScope.ASSIGNED) {
            main = builder.and(main, builder.notEqual(root.get("status"), RepairOrderStatus.WAIT_ACCEPT));
        }
        return builder.or(main, builder.exists(helpers));
    }

    /**
     * 日期范围按本地日处理：起点包含、终点不包含。
     */
    private static void addDateRange(List<Predicate> predicates,
                                     CriteriaBuilder builder,
                                     Root<RepairOrder> root,
                                     String column,
                                     LocalDate from,
                                     LocalDate to) {
        if (null != from) {
            predicates.add(builder.greaterThanOrEqualTo(root.get(column), from.atStartOfDay()));
        }
        if (null != to) {
            predicates.add(builder.lessThan(root.get(column), to.plusDays(1).atStartOfDay()));
        }
    }
}
