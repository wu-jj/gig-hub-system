package com.scxd.gig.audit.repository;

import com.scxd.gig.audit.command.query.AuditQueryCommand;
import com.scxd.gig.audit.entity.BizEvent;
import com.scxd.gig.audit.enums.AuditBusinessType;
import com.scxd.gig.util.SpecificationUtil;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 业务事件流水仓储。
 * 只提供查询与新增，不暴露任何修改或删除历史事件的方法。
 */
public interface BizEventRepository extends JpaRepository<BizEvent, Long>, JpaSpecificationExecutor<BizEvent> {

    /** 当前阶段已登记过的上级接管不再重复显示。 */
    boolean existsByBusinessNoAndActionAndOperatorIdAndOccurredAtGreaterThanEqual(
            String businessNo, String action, Long operatorId, LocalDateTime since);

    /** 按业务单号取完整过程链，按业务生效时间升序，用于详情追溯。 */
    List<BizEvent> findByBusinessNoOrderByOccurredAtAscIdAsc(String businessNo);

    /**
     * 按业务单号与业务域取过程链。
     */
    List<BizEvent> findByBusinessNoAndBusinessTypeOrderByOccurredAtAscIdAsc(String businessNo, AuditBusinessType businessType);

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
