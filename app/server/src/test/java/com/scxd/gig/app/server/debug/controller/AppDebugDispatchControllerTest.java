package com.scxd.gig.app.server.debug.controller;

import com.scxd.gig.app.server.debug.dto.AppDebugDispatchRequest;
import com.scxd.gig.debug.enums.AssignType;
import com.scxd.gig.debug.service.DebugOrderService;
import com.scxd.gig.exception.ServiceException;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class AppDebugDispatchControllerTest {

    @ParameterizedTest(name = "第 {0} 项未完成或未确认时拒绝提交")
    @ValueSource(ints = {0, 1, 2, 3, 4})
    void requiresEveryPreparationConfirmation(int index) {
        DebugOrderService service = mock(DebugOrderService.class);
        AppDebugDispatchController controller = new AppDebugDispatchController(service);
        Boolean[] checks = new Boolean[5];
        Arrays.fill(checks, true);

        checks[index] = false;
        assertThatThrownBy(() -> controller.dispatch(toRequest(checks))).isInstanceOf(ServiceException.class);
        checks[index] = null;
        assertThatThrownBy(() -> controller.dispatch(toRequest(checks))).isInstanceOf(ServiceException.class);
        verifyNoInteractions(service);
    }

    private AppDebugDispatchRequest toRequest(Boolean[] checks) {
        return new AppDebugDispatchRequest("dispatch-request", 1L, 2L, 3L, null, null, null, null,
                checks[0], checks[1], checks[2], checks[3], checks[4], AssignType.RANDOM, null);
    }
}
