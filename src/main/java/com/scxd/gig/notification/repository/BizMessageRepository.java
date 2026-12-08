package com.scxd.gig.notification.repository;

import com.scxd.gig.notification.command.query.MessageQueryCommand;
import com.scxd.gig.notification.entity.BizMessage;
import com.scxd.gig.notification.enums.MessageType;
import com.scxd.gig.util.SpecificationUtil;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * 站内消息仓储。
 * 只提供查询与新增；已读与推送回执通过实体方法登记，不开放任意更新。
 */
public interface BizMessageRepository extends JpaRepository<BizMessage, Long>, JpaSpecificationExecutor<BizMessage> {

    /**
     * 同来源事件、同接收人、同类型只保留一条消息。
     */
    boolean existsByEventNoAndRecipientIdAndType(String eventNo, Long recipientId, MessageType type);

    long countByRecipientIdAndReadAtIsNull(Long recipientId);

    List<BizMessage> findByMessageNoInAndRecipientId(Collection<String> messageNos, Long recipientId);

    default Specification<BizMessage> toSpecification(Long recipientId, MessageQueryCommand command) {
        return (root, query, builder) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(builder.equal(root.get("recipientId"), recipientId));
            if (null != command) {
                MessageType type = MessageType.of(command.type());
                if (null != type) {
                    predicates.add(builder.equal(root.get("type"), type));
                }
                SpecificationUtil.addStringValuePredicate(predicates, builder, root, "bizNo", command.bizNo());
                if (Boolean.TRUE.equals(command.read())) {
                    predicates.add(builder.isNotNull(root.get("readAt")));
                } else if (Boolean.FALSE.equals(command.read())) {
                    predicates.add(builder.isNull(root.get("readAt")));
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
