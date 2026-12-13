package com.scxd.gig.report.repository;

import com.scxd.gig.debug.entity.*;
import com.scxd.gig.organization.entity.ProductionLine;
import com.scxd.gig.organization.entity.Workshop;
import com.scxd.gig.purchase.entity.PurchaseItem;
import com.scxd.gig.purchase.entity.PurchaseOrder;
import com.scxd.gig.repair.entity.*;
import com.scxd.gig.report.command.ReportQuery;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 按已授权车间和业务日批量取数。时间和业务写入使用相同的 JPA LocalDateTime 映射。
 * 主表不连接一对多明细，避免轮次、派次和物品行的笛卡尔积。明细只查询入选主单的唯一业务号。
 */
@Repository
@RequiredArgsConstructor
public class ReportRepository {
    private final EntityManager em;
    private static final int BATCH = 500;

    public Map<Long, String> workshops(Set<Long> ids) {
        return em.createQuery("select s from Workshop s where s.id in :ids", Workshop.class)
                .setParameter("ids", ids).getResultList().stream().collect(Collectors.toMap(Workshop::getId, Workshop::getName));
    }

    public Map<Long, ProductionLine> lines(Set<Long> ids) {
        return em.createQuery("select l from ProductionLine l where l.workshopId in :ids", ProductionLine.class)
                .setParameter("ids", ids).getResultList().stream().collect(Collectors.toMap(ProductionLine::getId, Function.identity()));
    }

    /** 派工批次没有人员快照。只补本范围内的称呼，不向外车间扩查账号。 */
    public Map<Long, String> workers(Set<Long> ids) {
        Map<Long, String> result = new HashMap<>();
        for (Object[] row : em.createQuery("""
                select u.id, coalesce(nullif(trim(u.displayName),''), nullif(trim(u.nickname),''), u.username), u.employeeNo
                from UserInfo u where u.workshopId in :ids
                """, Object[].class).setParameter("ids", ids).getResultList()) {
            String number = (String) row[2];
            result.put((Long) row[0], row[1] + (number == null || number.isBlank() ? "" : " " + number));
        }
        return result;
    }

    /** 不加当前时间或关键词限制，避免把后来已重提的旧版本误判为最新版本。 */
    public Map<String, Integer> latestVersions(Set<Long> ids, List<String> groups) {
        Map<String, Integer> result = new HashMap<>();
        for (int i = 0; i < groups.size(); i += BATCH) {
            for (Object[] row : em.createQuery("""
                    select p.groupNo, max(p.version) from PurchaseOrder p
                    where p.workshopId in :ids and p.groupNo in :groups group by p.groupNo
                    """, Object[].class).setParameter("ids", ids)
                    .setParameter("groups", groups.subList(i, Math.min(groups.size(), i + BATCH))).getResultList()) {
                result.put((String) row[0], (Integer) row[1]);
            }
        }
        return result;
    }

    public List<DebugOrder> debug(ReportQuery query, Set<Long> ids) {
        return orders(query, ids, DebugOrder.class, "coalesce(o.firstDispatchedAt, o.createdTime)");
    }

    public List<RepairOrder> repairs(ReportQuery query, Set<Long> ids) {
        return orders(query, ids, RepairOrder.class, "o.dispatchedAt");
    }

    public List<PurchaseOrder> purchases(ReportQuery query, Set<Long> ids) {
        return orders(query, ids, PurchaseOrder.class, "o.submittedAt");
    }

    /** 查询结构由上述固定入口指定，客户端条件仅作为参数。 */
    private <T> List<T> orders(ReportQuery query, Set<Long> ids, Class<T> type, String date) {
        return em.createQuery("""
                select o from %s o where o.workshopId in :ids and %s >= :start and %s < :end
                order by %s desc, o.id desc
                """.formatted(type.getSimpleName(), date, date, date), type)
                .setParameter("ids", ids).setParameter("start", query.startDate().atStartOfDay())
                .setParameter("end", query.endDate().plusDays(1).atStartOfDay()).getResultList();
    }

    public Map<String, List<DebugDispatch>> dispatches(List<String> numbers) {
        return details(numbers, DebugDispatch.class, "orderNo", "dispatchNo", DebugDispatch::getOrderNo);
    }

    public Map<String, List<DebugFeedback>> feedbacks(List<String> numbers) {
        return details(numbers, DebugFeedback.class, "orderNo", "id", DebugFeedback::getOrderNo);
    }

    public Map<String, List<DebugRound>> inspections(List<String> numbers) {
        return details(numbers, DebugRound.class, "orderNo", "roundNo", DebugRound::getOrderNo);
    }

    public Map<String, List<DebugDefect>> defects(List<String> numbers) {
        return details(numbers, DebugDefect.class, "orderNo", "roundNo, d.seq", DebugDefect::getOrderNo);
    }

    public Map<String, List<RepairRound>> rounds(List<String> numbers) {
        return details(numbers, RepairRound.class, "repairNo", "roundNo", RepairRound::getRepairNo);
    }

    public Map<String, List<RepairWaitRecord>> waits(List<String> numbers) {
        return details(numbers, RepairWaitRecord.class, "repairNo", "startedAt", RepairWaitRecord::getRepairNo);
    }

    public Map<String, List<RepairAssignment>> assignments(List<String> numbers) {
        return details(numbers, RepairAssignment.class, "repairNo", "assignmentNo", RepairAssignment::getRepairNo);
    }

    public Map<String, List<PurchaseItem>> items(List<String> numbers) {
        return details(numbers, PurchaseItem.class, "purchaseNo", "seq", PurchaseItem::getPurchaseNo);
    }

    private <T> Map<String, List<T>> details(List<String> numbers, Class<T> type, String key, String sort,
                                             Function<T, String> number) {
        String jpql = "select d from %s d where d.%s in :numbers order by d.%s, d.%s"
                .formatted(type.getSimpleName(), key, key, sort);
        Map<String, List<T>> result = new HashMap<>();
        for (int i = 0; i < numbers.size(); i += BATCH) {
            List<String> batch = numbers.subList(i, Math.min(numbers.size(), i + BATCH));
            for (T row : em.createQuery(jpql, type).setParameter("numbers", batch).getResultList()) {
                result.computeIfAbsent(number.apply(row), ignored -> new ArrayList<>()).add(row);
            }
        }
        return result;
    }
}
