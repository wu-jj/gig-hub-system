package com.scxd.gig.notification.repository;

import com.scxd.gig.audit.enums.AuditBusinessType;
import com.scxd.gig.notification.command.query.TodoQueryCommand;
import com.scxd.gig.notification.entity.BizTodo;
import com.scxd.gig.notification.enums.TodoStatus;
import com.scxd.gig.notification.enums.TodoType;
import com.scxd.gig.util.SpecificationUtil;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 待办仓储。
 * 同一负责人、同一类型、同一业务单号唯一；状态变更通过实体方法完成。
 */
public interface BizTodoRepository extends JpaRepository<BizTodo, Long>, JpaSpecificationExecutor<BizTodo> {

    Optional<BizTodo> findByOwnerIdAndTypeAndBizNo(Long ownerId, TodoType type, String bizNo);

    List<BizTodo> findByTypeAndBizNo(TodoType type, String bizNo);

    List<BizTodo> findByTypeAndBizNoAndStatus(TodoType type, String bizNo, TodoStatus status);

    default Specification<BizTodo> toSpecification(Long ownerId, TodoQueryCommand command) {
        return (root, query, builder) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(builder.equal(root.get("ownerId"), ownerId));
            if (null != command) {
                TodoType type = TodoType.of(command.type());
                if (null != type) {
                    predicates.add(builder.equal(root.get("type"), type));
                }
                AuditBusinessType bizType = AuditBusinessType.of(command.bizType());
                if (null != bizType) {
                    predicates.add(builder.equal(root.get("bizType"), bizType));
                }
                SpecificationUtil.addStringValuePredicate(predicates, builder, root, "bizNo", command.bizNo());
                if (StringUtils.hasText(command.status())) {
                    predicates.add(builder.equal(root.get("status"), TodoStatus.of(command.status())));
                }
                if (null != command.createdFrom()) {
                    predicates.add(builder.greaterThanOrEqualTo(root.get("createdAt"), command.createdFrom()));
                }
                if (null != command.createdTo()) {
                    predicates.add(builder.lessThanOrEqualTo(root.get("createdAt"), command.createdTo()));
                }
            }
            return builder.and(predicates.toArray(new Predicate[0]));
        };
    }
}
