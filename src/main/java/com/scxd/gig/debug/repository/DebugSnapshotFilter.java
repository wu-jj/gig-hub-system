package com.scxd.gig.debug.repository;

import com.scxd.gig.debug.entity.DebugOrder;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import org.springframework.util.StringUtils;

import java.util.List;

import static com.scxd.gig.util.SpecificationUtil.containsPattern;

/** 调试任务与待检池共用主单快照筛选，无需向一线人员开放基础资料查询权限。 */
final class DebugSnapshotFilter {

    private DebugSnapshotFilter() {
    }

    /** 各条件取交集，机台号与机台名称任一匹配即可。 */
    static void add(List<Predicate> filters, CriteriaBuilder builder, Root<DebugOrder> order,
                    String product, String process, String machine) {
        if (StringUtils.hasText(product)) {
            filters.add(builder.like(order.get("productModel"), containsPattern(product), '!'));
        }
        if (StringUtils.hasText(process)) {
            filters.add(builder.like(order.get("processName"), containsPattern(process), '!'));
        }
        if (StringUtils.hasText(machine)) {
            String keyword = containsPattern(machine);
            filters.add(builder.or(builder.like(order.get("machineCode"), keyword, '!'),
                    builder.like(order.get("machineName"), keyword, '!')));
        }
    }
}
