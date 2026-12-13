package com.scxd.gig.app.server.inspection.repository;

import com.scxd.gig.app.server.inspection.dto.InspectionHistoryDTO;
import com.scxd.gig.debug.enums.InspectionResult;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class InspectionHistoryRepositoryTest {

    private final EntityManager entityManager = mock(EntityManager.class);
    private final InspectionHistoryRepository repository = new InspectionHistoryRepository(entityManager);

    @Test
    @SuppressWarnings("unchecked")
    void queriesOwnWorkshopAndJudgementForRowsAndCount() {
        TypedQuery<InspectionHistoryDTO> rows = mock(TypedQuery.class, RETURNS_SELF);
        TypedQuery<Long> count = mock(TypedQuery.class, RETURNS_SELF);
        when(entityManager.createQuery(contains("r.inspectedBy = :userId"), eq(InspectionHistoryDTO.class))).thenReturn(rows);
        when(entityManager.createQuery(contains("o.workshopId = :workshopId"), eq(Long.class))).thenReturn(count);
        var record = new InspectionHistoryDTO("DBG1", 2, InspectionResult.QUALIFIED,
                LocalDateTime.of(2026, 12, 11, 13, 0), "M01", "P1", "试切");
        when(rows.getResultList()).thenReturn(List.of(record));
        when(count.getSingleResult()).thenReturn(21L);

        var page = repository.findByInspector(19L, 4L, InspectionResult.QUALIFIED, PageRequest.of(1, 20));

        assertThat(page.getContent()).containsExactly(record);
        assertThat(page.getTotalElements()).isEqualTo(21);
        assertThat(page.getNumber()).isEqualTo(1);
        verify(rows).setParameter("workshopId", 19L);
        verify(rows).setParameter("userId", 4L);
        verify(rows).setParameter("result", InspectionResult.QUALIFIED);
        verify(rows).setFirstResult(20);
        verify(rows).setMaxResults(20);
        verify(count).setParameter("workshopId", 19L);
        verify(count).setParameter("userId", 4L);
        verify(count).setParameter("result", InspectionResult.QUALIFIED);
    }

}
