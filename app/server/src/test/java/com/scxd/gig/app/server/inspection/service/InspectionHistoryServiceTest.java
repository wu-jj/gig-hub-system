package com.scxd.gig.app.server.inspection.service;

import com.scxd.gig.app.server.inspection.repository.InspectionHistoryRepository;
import com.scxd.gig.app.server.security.AppDirectorAccess;
import com.scxd.gig.debug.enums.InspectionResult;
import com.scxd.gig.exception.ServiceException;
import com.scxd.gig.security.authorization.BizRole;
import com.scxd.gig.security.authorization.OperatorContext;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class InspectionHistoryServiceTest {

    private final InspectionHistoryRepository repository = mock(InspectionHistoryRepository.class);
    private final AppDirectorAccess access = mock(AppDirectorAccess.class);
    private final InspectionHistoryService service = new InspectionHistoryService(repository, access);

    @Test
    void usesAuthorizedWorkshopAndUserForHistory() {
        when(access.requireInspectionHistory()).thenReturn(new OperatorContext(
                4L, "inspector", null, null, 2L, 19L, Set.of(BizRole.INSPECTOR), "APP", Set.of(100111L)));
        when(repository.findByInspector(19L, 4L, InspectionResult.QUALIFIED, PageRequest.of(1, 20)))
                .thenReturn(Page.empty());

        assertThat(service.query(InspectionResult.QUALIFIED, 2, 20)).isNotNull();
    }

    @Test
    void rejectsPagesOutsideSupportedRangeBeforeQuerying() {
        assertThatThrownBy(() -> service.query(null, 0, 20)).isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> service.query(null, 1, 101)).isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> service.query(null, Integer.MAX_VALUE, 100)).isInstanceOf(ServiceException.class);
        verifyNoInteractions(repository);
    }
}
