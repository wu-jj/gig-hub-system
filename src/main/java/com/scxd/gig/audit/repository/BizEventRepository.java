package com.scxd.gig.audit.repository;

import com.scxd.gig.audit.command.query.AuditQueryCommand;
import com.scxd.gig.audit.entity.BizEvent;
import com.scxd.gig.audit.enums.AuditBusinessType;
import com.scxd.gig.util.SpecificationUtil;
import jakarta.persistence.LockModeType;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 业务事件流水仓储。
 * 只提供查询与新增，不暴露任何修改或删除历史事件的方法。
 */
public interface BizEventRepository extends JpaRepository<BizEvent, Long>, JpaSpecificationExecutor<BizEvent> {

    /** 锁定读获取已提交的最新结果，避免等待主单锁后仍从事务旧快照判重。 */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<BizEvent> findFirstByBusinessTypeAndBusinessNoAndAction(
            AuditBusinessType businessType, String businessNo, String action);

    /** 当前阶段已登记过的上级接管不再重复显示。 */
    boolean existsByBusinessTypeAndBusinessNoAndActionAndOperatorIdAndOccurredAtGreaterThanEqual(
            AuditBusinessType businessType, String businessNo, String action, Long operatorId, LocalDateTime since);

    /** 同号历史单按业务域隔离，多个环节合并后按生效时间和流水主键排序。 */
    List<BizEvent> findByBusinessNoAndBusinessTypeInOrderByOccurredAtAscIdAsc(
            String businessNo, List<AuditBusinessType> businessTypes);

    default Specification<BizEvent> toSpecification(AuditQueryCommand command) {
        return (root, query, builder) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (null != command) {
                AuditBusinessType businessType = AuditBusinessType.of(command.businessType());
                if (null != businessType) {
                    predicates.add(builder.equal(root.get("businessType"), businessType));
                }
                SpecificationUtil.addStringValuePredicate(predicates, builder, root, "businessNo", command.businessNo());
                SpecificationUtil.addStringValuePredicate(predicates, builder, root, "action", command.action());
                if (null != command.operatorId()) {
                    predicates.add(builder.equal(root.get("operatorId"), command.operatorId()));
                }
                if (null != command.occurredFrom()) {
                    predicates.add(builder.greaterThanOrEqualTo(root.get("occurredAt"), command.occurredFrom()));
                }
                if (null != command.occurredTo()) {
                    predicates.add(builder.lessThanOrEqualTo(root.get("occurredAt"), command.occurredTo()));
                }
            }
            return builder.and(predicates.toArray(new Predicate[0]));
        };
    }
}
