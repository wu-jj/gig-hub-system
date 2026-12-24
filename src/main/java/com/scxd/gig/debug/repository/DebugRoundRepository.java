package com.scxd.gig.debug.repository;

import com.scxd.gig.debug.command.query.InspectionPoolCommand;
import com.scxd.gig.debug.entity.DebugOrder;
import com.scxd.gig.debug.entity.DebugRound;
import com.scxd.gig.debug.enums.DebugOrderStatus;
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

    /** 上传、送检、领取和判定统一按主单、轮次的顺序加锁。 */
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
     * 车间主任只读全车间。检验员无论传入何种筛选值，都只能看未领取和本人领取的轮次。
     *
     * @param workshopId 当前用户所属车间
     * @param operatorId 当前用户标识
     * @param directorView 由服务端按当前角色和使用端确定的主任只读范围
     * @param command    筛选条件
     */
    default Specification<DebugRound> toPoolSpecification(Long workshopId, Long operatorId, boolean directorView,
                                                          InspectionPoolCommand command) {
        return (root, query, builder) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(builder.isNotNull(root.get("submittedAt")));
            predicates.add(builder.isNull(root.get("inspectionResult")));
            predicates.add(root.get("orderNo").in(orderNoSubquery(query, builder, root, workshopId, command)));

            if (!directorView) {
                predicates.add(builder.or(builder.isNull(root.get("claimedBy")), builder.equal(root.get("claimedBy"), operatorId)));
            }
            String claimState = command == null || command.claimState() == null ? "" : command.claimState().trim();
            if ("UNCLAIMED".equalsIgnoreCase(claimState)) {
                predicates.add(builder.isNull(root.get("claimedBy")));
            } else if ("MINE".equalsIgnoreCase(claimState)) {
                predicates.add(builder.equal(root.get("claimedBy"), operatorId));
            } else if ("CLAIMED".equalsIgnoreCase(claimState)) {
                predicates.add(builder.isNotNull(root.get("claimedBy")));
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
     * 同时核对车间、主单状态和当前轮，排除已作废的主单和已经转入下一轮的历史记录。
     */
    private static Subquery<String> orderNoSubquery(jakarta.persistence.criteria.CriteriaQuery<?> query,
                                                    jakarta.persistence.criteria.CriteriaBuilder builder,
                                                    Root<DebugRound> round,
                                                    Long workshopId,
                                                    InspectionPoolCommand command) {
        Subquery<String> subquery = query.subquery(String.class);
        Root<DebugOrder> order = subquery.from(DebugOrder.class);
        List<Predicate> predicates = new ArrayList<>();
        predicates.add(builder.equal(order.get("workshopId"), workshopId));
        predicates.add(builder.equal(order.get("status"), DebugOrderStatus.WAIT_INSPECT));
        predicates.add(builder.equal(order.get("currentRoundNo"), round.get("roundNo")));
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
