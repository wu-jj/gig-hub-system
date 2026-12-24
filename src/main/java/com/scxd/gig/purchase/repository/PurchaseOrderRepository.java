package com.scxd.gig.purchase.repository;

import com.scxd.gig.purchase.command.query.PurchaseQueryCommand;
import com.scxd.gig.purchase.dto.PurchasePersonDTO;
import com.scxd.gig.purchase.entity.PurchaseItem;
import com.scxd.gig.purchase.entity.PurchaseOrder;
import com.scxd.gig.purchase.enums.PurchaseOrderStatus;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * 采购版本单仓储。
 * 只提供查询与受控更新，不提供任何物理删除入口：驳回版本与旧版本明细必须保留。
 */
public interface PurchaseOrderRepository extends JpaRepository<PurchaseOrder, Long>,
        JpaSpecificationExecutor<PurchaseOrder> {

    Optional<PurchaseOrder> findByPurchaseNo(String purchaseNo);

    /** 先限定可查记录，再按原申请人取最近一张采购单的快照。改派后的领用人不替代原申请人。 */
    @Query("""
            select new com.scxd.gig.purchase.dto.PurchasePersonDTO(p.requesterId, p.requesterSnapshot)
            from PurchaseOrder p where p.id in (
                select max(s.id) from PurchaseOrder s
                where (:workshopId is null or s.workshopId = :workshopId)
                  and (:viewerId is null or s.requesterId = :viewerId or s.currentReceiverId = :viewerId)
                group by s.requesterId
            ) order by p.requesterSnapshot, p.requesterId
            """)
    List<PurchasePersonDTO> findRequesters(@Param("workshopId") Long workshopId, @Param("viewerId") Long viewerId);

    /** 包含驳回历史的实际审批人，待审批记录不产生空选项。 */
    @Query("""
            select new com.scxd.gig.purchase.dto.PurchasePersonDTO(p.approvalBy, p.approvalSnapshot)
            from PurchaseOrder p where p.id in (
                select max(s.id) from PurchaseOrder s
                where (:workshopId is null or s.workshopId = :workshopId)
                  and (:viewerId is null or s.requesterId = :viewerId or s.currentReceiverId = :viewerId)
                  and s.approvalBy is not null
                group by s.approvalBy
            ) order by p.approvalSnapshot, p.approvalBy
            """)
    List<PurchasePersonDTO> findApprovers(@Param("workshopId") Long workshopId, @Param("viewerId") Long viewerId);

    /**
     * 同采购组的全部版本，按版本号升序，用于版本历史与「最新有效版本」判定。
     */
    List<PurchaseOrder> findByGroupNoOrderByVersionAsc(String groupNo);

    /**
     * 同维修单下的全部采购版本，用于维修详情展示采购状态摘要。
     */
    List<PurchaseOrder> findByRepairNoOrderBySubmittedAtAscIdAsc(String repairNo);

    /** 只取每组实际最新且在当前人员可读范围内的版本，不用旧版本替代。 */
    @Query("""
            select p from PurchaseOrder p
            where p.repairNo = :repairNo and p.workshopId = :workshopId
              and (:requesterId is null or p.requesterId = :requesterId or p.currentReceiverId = :requesterId)
              and p.version = (select max(newer.version) from PurchaseOrder newer where newer.groupNo = p.groupNo)
            order by p.submittedAt desc, p.id desc
            """)
    List<PurchaseOrder> findLatestForRepair(@Param("repairNo") String repairNo, @Param("workshopId") Long workshopId,
                                           @Param("requesterId") Long requesterId);

    /**
     * 同维修单下指定状态的采购版本，用于识别未处置采购。
     */
    List<PurchaseOrder> findByRepairNoAndStatusInOrderBySubmittedAtAscIdAsc(String repairNo,
                                                                           Collection<PurchaseOrderStatus> statuses);

    /**
     * 列表查询：先按车间与人员范围收敛，再叠加筛选条件。
     *
     * @param workshopId  车间范围，超级管理员为 null 表示全厂
     * @param requesterId 强制归属的申请维修员，维修员本人查询时传入
     * @param command     筛选条件
     */
    default Specification<PurchaseOrder> toSpecification(Long workshopId,
                                                          Long requesterId,
                                                          PurchaseQueryCommand command) {
        return (root, query, builder) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (null != workshopId) {
                predicates.add(builder.equal(root.get("workshopId"), workshopId));
            }
            if (null != requesterId) {
                predicates.add(builder.or(builder.equal(root.get("requesterId"), requesterId),
                        builder.equal(root.get("currentReceiverId"), requesterId)));
            }
            if (null != command) {
                if (StringUtils.hasText(command.status())) {
                    predicates.add(builder.equal(root.get("status"), PurchaseOrderStatus.of(command.status())));
                }
                if (StringUtils.hasText(command.repairNo())) {
                    predicates.add(builder.equal(root.get("repairNo"), command.repairNo().trim()));
                }
                if (StringUtils.hasText(command.groupNo())) {
                    predicates.add(builder.equal(root.get("groupNo"), command.groupNo().trim()));
                }
                if (null != command.requesterId()) {
                    predicates.add(builder.equal(root.get("requesterId"), command.requesterId()));
                }
                if (null != command.approverId()) {
                    predicates.add(builder.equal(root.get("approvalBy"), command.approverId()));
                }
                if (StringUtils.hasText(command.keyword())) {
                    String keyword = "%" + command.keyword().trim() + "%";
                    predicates.add(builder.or(
                            builder.like(root.get("purchaseNo"), keyword),
                            builder.like(root.get("groupNo"), keyword),
                            builder.like(root.get("repairNo"), keyword)));
                }
                if (StringUtils.hasText(command.itemKeyword())) {
                    predicates.add(itemKeywordPredicate(root, query, builder, command.itemKeyword().trim()));
                }
                if (Boolean.TRUE.equals(command.latestOnly())) {
                    predicates.add(latestVersionPredicate(root, query, builder));
                }
                addDateRange(predicates, builder, root, "submittedAt",
                        command.submittedFrom(), command.submittedTo());
            }
            return builder.and(predicates.toArray(new Predicate[0]));
        };
    }

    /**
     * 物品关键词按明细名称或规格匹配，只命中包含该物品的采购版本。
     */
    private static Predicate itemKeywordPredicate(Root<PurchaseOrder> root,
                                                  CriteriaQuery<?> query,
                                                  CriteriaBuilder builder,
                                                  String itemKeyword) {
        String pattern = "%" + itemKeyword + "%";
        Subquery<String> subquery = query.subquery(String.class);
        Root<PurchaseItem> item = subquery.from(PurchaseItem.class);
        subquery.select(item.get("purchaseNo"))
                .where(builder.or(
                        builder.like(item.get("name"), pattern),
                        builder.like(item.get("specification"), pattern)));
        return root.get("purchaseNo").in(subquery);
    }

    /**
     * 只保留各采购组的最新版本：同组不存在更高版本号。
     */
    private static Predicate latestVersionPredicate(Root<PurchaseOrder> root,
                                                    CriteriaQuery<?> query,
                                                    CriteriaBuilder builder) {
        Subquery<Integer> subquery = query.subquery(Integer.class);
        Root<PurchaseOrder> newer = subquery.from(PurchaseOrder.class);
        subquery.select(builder.max(newer.get("version")))
                .where(builder.equal(newer.get("groupNo"), root.get("groupNo")));
        return builder.equal(root.get("version"), subquery);
    }

    /**
     * 日期范围按本地日处理：起点包含、终点不包含。
     */
    private static void addDateRange(List<Predicate> predicates,
                                     CriteriaBuilder builder,
                                     Root<PurchaseOrder> root,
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
