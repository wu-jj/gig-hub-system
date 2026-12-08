package com.scxd.gig.repair.repository;

import com.scxd.gig.repair.command.query.RepairQueryCommand;
import com.scxd.gig.repair.entity.RepairOrder;
import com.scxd.gig.repair.enums.RepairObjectType;
import com.scxd.gig.repair.enums.RepairOrderStatus;
import com.scxd.gig.repair.enums.RepairUrgency;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 维修单主单仓储。
 * 只提供查询与受控更新，不提供任何物理删除入口。
 */
public interface RepairOrderRepository extends JpaRepository<RepairOrder, Long>, JpaSpecificationExecutor<RepairOrder> {

    Optional<RepairOrder> findByRepairNo(String repairNo);

    /**
     * 列表查询：先按车间与人员范围收敛，再叠加筛选条件。
     *
     * @param workshopId 车间范围，超级管理员为 null 表示全厂
     * @param assigneeId 强制归属的维修员，维修员本人查询时传入
     * @param command    筛选条件
     */
    default Specification<RepairOrder> toSpecification(Long workshopId, Long assigneeId, RepairQueryCommand command) {
        return (root, query, builder) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (null != workshopId) {
                predicates.add(builder.equal(root.get("workshopId"), workshopId));
            }
            if (null != assigneeId) {
                predicates.add(builder.equal(root.get("assigneeId"), assigneeId));
            }
            if (null != command) {
                if (StringUtils.hasText(command.status())) {
                    predicates.add(builder.equal(root.get("status"), RepairOrderStatus.of(command.status())));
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
                if (StringUtils.hasText(command.keyword())) {
                    String keyword = "%" + command.keyword().trim() + "%";
                    predicates.add(builder.or(
                            builder.like(root.get("repairNo"), keyword),
                            builder.like(root.get("machineCode"), keyword),
                            builder.like(root.get("objectName"), keyword)));
                }
                addDateRange(predicates, builder, root, "dispatchedAt",
                        command.dispatchedFrom(), command.dispatchedTo());
            }
            return builder.and(predicates.toArray(new Predicate[0]));
        };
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
