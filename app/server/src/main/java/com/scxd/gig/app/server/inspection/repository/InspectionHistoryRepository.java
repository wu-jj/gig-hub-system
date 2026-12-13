package com.scxd.gig.app.server.inspection.repository;

import com.scxd.gig.app.server.inspection.dto.InspectionHistoryDTO;
import com.scxd.gig.debug.enums.InspectionResult;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

/** 按车间、检验员和判定结果查询调试轮次，列表与总数采用相同条件。 */
@Repository
@RequiredArgsConstructor
public class InspectionHistoryRepository {

    private static final String SCOPE = """
            FROM DebugRound r, DebugOrder o
            WHERE o.orderNo = r.orderNo AND o.workshopId = :workshopId
              AND r.inspectedBy = :userId AND r.inspectedAt IS NOT NULL
              AND r.inspectionResult IS NOT NULL
            """;

    private final EntityManager entityManager;

    public Page<InspectionHistoryDTO> findByInspector(Long workshopId, Long userId,
                                                     InspectionResult result, PageRequest pageRequest) {
        // 以实际判定轮次为来源，避免待办重开时丢失早期轮次。
        String scope = SCOPE + (result == null ? "" : " AND r.inspectionResult = :result");
        var rows = entityManager.createQuery("""
                SELECT new com.scxd.gig.app.server.inspection.dto.InspectionHistoryDTO(
                    r.orderNo, r.roundNo, r.inspectionResult, r.inspectedAt,
                    o.machineCode, o.productModel, o.processName)
                """ + scope + " ORDER BY r.inspectedAt DESC, r.id DESC", InspectionHistoryDTO.class)
                .setParameter("workshopId", workshopId)
                .setParameter("userId", userId);
        var count = entityManager.createQuery("SELECT COUNT(r.id) " + scope, Long.class)
                .setParameter("workshopId", workshopId)
                .setParameter("userId", userId);
        if (result != null) {
            rows.setParameter("result", result);
            count.setParameter("result", result);
        }
        return new PageImpl<>(rows.setFirstResult((int) pageRequest.getOffset())
                .setMaxResults(pageRequest.getPageSize()).getResultList(), pageRequest, count.getSingleResult());
    }
}
