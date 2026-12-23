package com.scxd.gig.debug.repository;

import com.scxd.gig.debug.command.query.InspectionPoolCommand;
import com.scxd.gig.debug.entity.DebugOrder;
import com.scxd.gig.debug.entity.DebugRound;
import jakarta.persistence.LockModeType;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 调试轮次与检验结论仓储。
 * 轮次不删除、不覆盖：只提供查询与新增，送检、领取、判定通过领域方法一次性追加。
 */
public interface DebugRoundRepository extends JpaRepository<DebugRound, Long>, JpaSpecificationExecutor<DebugRound> {

    Optional<DebugRound> findByOrderNoAndRoundNo(String orderNo, Integer roundNo);

    /** 上传与送检统一按主单、轮次的顺序加锁，重派沿用原轮，当前派次取自主单。 */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<DebugRound> findForUpdateByOrderNoAndRoundNo(String orderNo, Integer roundNo);

    /**
     * 检验佐证上传与本轮判定共用实际轮次行。主单的当前轮和状态在锁定查询中核对，
     * 避免复用读取车间归属时缓存的主单。准备反馈重派可沿用同一轮，派次以主单为准。
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select r from DebugRound r, DebugOrder o
            where r.orderNo = :orderNo and r.roundNo = :roundNo
              and o.orderNo = r.orderNo and o.currentRoundNo = r.roundNo
              and o.status = com.scxd.gig.debug.enums.DebugOrderStatus.WAIT_INSPECT
              and (:dispatchNo is null or o.currentDispatchNo = :dispatchNo)
            """)
    Optional<DebugRound> lockCurrentInspection(@Param("orderNo") String orderNo, @Param("roundNo") Integer roundNo,
                                               @Param("dispatchNo") Integer dispatchNo);

    List<DebugRound> findByOrderNoOrderByRoundNoAsc(String orderNo);

    /**
     * 本车间待检池：只返回已送检且当前轮尚未判定的轮次。
     * 池中包含未领取任务与本人已领取任务，其他人已领取项退出可领取范围。
     *
     * @param workshopId 车间范围，超级管理员为 null 表示全厂
     * @param operatorId 当前检验员
     * @param command    筛选条件
     */
    default Specification<DebugRound> toPoolSpecification(Long workshopId, Long operatorId, InspectionPoolCommand command) {
        return (root, query, builder) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(builder.isNotNull(root.get("submittedAt")));
            predicates.add(builder.isNull(root.get("inspectionResult")));
            predicates.add(root.get("orderNo").in(orderNoSubquery(query, builder, workshopId, command)));

            String claimState = null == command ? null : command.claimState();
            if (StringUtils.hasText(claimState) && "UNCLAIMED".equalsIgnoreCase(claimState.trim())) {
                predicates.add(builder.isNull(root.get("claimedBy")));
            } else if (StringUtils.hasText(claimState) && "MINE".equalsIgnoreCase(claimState.trim())) {
                predicates.add(builder.equal(root.get("claimedBy"), operatorId));
            } else {
                predicates.add(builder.or(
                        builder.isNull(root.get("claimedBy")),
                        builder.equal(root.get("claimedBy"), operatorId)));
            }

            if (null != command) {
                if (StringUtils.hasText(command.orderNo())) {
                    predicates.add(builder.equal(root.get("orderNo"), command.orderNo().trim()));
                }
                if (null != command.submittedFrom()) {
                    predicates.add(builder.greaterThanOrEqualTo(root.get("submittedAt"),
                            command.submittedFrom().atStartOfDay()));
                }
                if (null != command.submittedTo()) {
                    predicates.add(builder.lessThan(root.get("submittedAt"),
                            command.submittedTo().plusDays(1).atStartOfDay()));
                }
            }
            return builder.and(predicates.toArray(new Predicate[0]));
        };
    }

    /**
     * 待检池的车间与基础资料范围通过主单子查询收敛，避免轮次表持有主单外键关联。
     */
    private static Subquery<String> orderNoSubquery(jakarta.persistence.criteria.CriteriaQuery<?> query,
                                                    jakarta.persistence.criteria.CriteriaBuilder builder,
                                                    Long workshopId,
                                                    InspectionPoolCommand command) {
        Subquery<String> subquery = query.subquery(String.class);
        Root<DebugOrder> order = subquery.from(DebugOrder.class);
        List<Predicate> predicates = new ArrayList<>();
        if (null != workshopId) {
            predicates.add(builder.equal(order.get("workshopId"), workshopId));
        }
        if (null != command) {
            DebugSnapshotFilter.add(predicates, builder, order, command.product(), command.process(), command.machine());
            if (null != command.productId()) {
                predicates.add(builder.equal(order.get("productId"), command.productId()));
            }
            if (null != command.processId()) {
                predicates.add(builder.equal(order.get("processId"), command.processId()));
            }
            if (null != command.machineId()) {
                predicates.add(builder.equal(order.get("machineId"), command.machineId()));
            }
        }
        return subquery.select(order.get("orderNo")).where(builder.and(predicates.toArray(new Predicate[0])));
    }
}
