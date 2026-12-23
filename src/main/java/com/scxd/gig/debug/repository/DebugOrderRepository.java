package com.scxd.gig.debug.repository;

import com.scxd.gig.debug.command.query.DebugQueryCommand;
import com.scxd.gig.debug.entity.DebugOrder;
import com.scxd.gig.debug.enums.DebugOrderStatus;
import com.scxd.gig.debug.enums.PreparationStatus;
import com.scxd.gig.util.SpecificationUtil;
import jakarta.persistence.LockModeType;
import jakarta.persistence.criteria.CriteriaBuilder;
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
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * 调试单主单仓储。
 * 只提供查询与受控更新，不提供任何物理删除入口。
 */
public interface DebugOrderRepository extends JpaRepository<DebugOrder, Long>, JpaSpecificationExecutor<DebugOrder> {

    Optional<DebugOrder> findByOrderNo(String orderNo);

    /** 附件预检只查车间，避免主单加锁前将旧的派次、人员和状态放入持久化上下文。 */
    @Query("select o.workshopId from DebugOrder o where o.orderNo = :orderNo")
    Optional<Long> findWorkshopIdByOrderNo(@Param("orderNo") String orderNo);

    /** 关联重建、执行照上传和送检均先锁定本车间的主单，再校验当前业务状态。 */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<DebugOrder> findByOrderNoAndWorkshopId(String orderNo, Long workshopId);

    List<DebugOrder> findByOrderNoIn(Collection<String> orderNos);

    /**
     * 列表查询：先按车间与人员范围收敛，再叠加筛选条件。
     *
     * @param workshopId 车间范围，超级管理员为 null 表示全厂
     * @param assigneeId 强制归属的调试员，调试员本人查询时传入
     * @param command    筛选条件
     */
    default Specification<DebugOrder> toSpecification(Long workshopId, Long assigneeId, DebugQueryCommand command) {
        return (root, query, builder) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (null != workshopId) {
                predicates.add(builder.equal(root.get("workshopId"), workshopId));
            }
            if (null != assigneeId) {
                predicates.add(builder.equal(root.get("currentAssigneeId"), assigneeId));
            }
            if (null != command) {
                DebugSnapshotFilter.add(predicates, builder, root, command.product(), command.process(), command.machine());
                if (StringUtils.hasText(command.status())) {
                    predicates.add(builder.equal(root.get("status"), DebugOrderStatus.of(command.status())));
                }
                if (Boolean.TRUE.equals(command.excludeWaitAccept())) {
                    predicates.add(builder.notEqual(root.get("status"), DebugOrderStatus.WAIT_ACCEPT));
                }
                if (StringUtils.hasText(command.preparationStatus())) {
                    predicates.add(builder.equal(root.get("preparationStatus"),
                            PreparationStatus.of(command.preparationStatus())));
                }
                if (null != command.machineId()) {
                    predicates.add(builder.equal(root.get("machineId"), command.machineId()));
                }
                if (null != command.lineId()) {
                    predicates.add(builder.equal(root.get("lineId"), command.lineId()));
                }
                if (null != command.productId()) {
                    predicates.add(builder.equal(root.get("productId"), command.productId()));
                }
                if (null != command.processId()) {
                    predicates.add(builder.equal(root.get("processId"), command.processId()));
                }
                if (null != command.assigneeId()) {
                    predicates.add(builder.equal(root.get("currentAssigneeId"), command.assigneeId()));
                }
                SpecificationUtil.addKeywordPredicate(predicates, builder, root, command.keyword(),
                        "orderNo", "machineCode", "machineName", "productModel", "processName");
                addDateRange(predicates, builder, root, "firstDispatchedAt",
                        command.dispatchedFrom(), command.dispatchedTo());
                addDateRange(predicates, builder, root, "createdTime",
                        command.createdFrom(), command.createdTo());
            }
            return builder.and(predicates.toArray(new Predicate[0]));
        };
    }

    /**
     * 日期范围按本地日处理：起点包含、终点不包含。
     */
    private static void addDateRange(List<Predicate> predicates,
                                     CriteriaBuilder builder,
                                     Root<DebugOrder> root,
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
