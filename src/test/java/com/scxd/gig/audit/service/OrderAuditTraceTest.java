package com.scxd.gig.audit.service;

import com.scxd.gig.attachment.repository.AttachmentRepository;
import com.scxd.gig.audit.command.AuditCommand;
import com.scxd.gig.audit.dto.AuditDTO;
import com.scxd.gig.audit.entity.BizEvent;
import com.scxd.gig.audit.enums.AuditBusinessType;
import com.scxd.gig.audit.repository.BizEventRepository;
import com.scxd.gig.debug.command.DebugDetailCommand;
import com.scxd.gig.debug.entity.DebugOrder;
import com.scxd.gig.debug.repository.DebugDefectRepository;
import com.scxd.gig.debug.repository.DebugDispatchRepository;
import com.scxd.gig.debug.repository.DebugFeedbackRepository;
import com.scxd.gig.debug.repository.DebugOrderRepository;
import com.scxd.gig.debug.repository.DebugPrepRecordRepository;
import com.scxd.gig.debug.repository.DebugRoundRepository;
import com.scxd.gig.debug.service.DebugOrderService;
import com.scxd.gig.exception.ForbiddenException;
import com.scxd.gig.exception.ServiceException;
import com.scxd.gig.security.authorization.BizRole;
import com.scxd.gig.security.authorization.CurrentOperatorService;
import com.scxd.gig.security.authorization.OperatorContext;
import com.scxd.gig.sequence.SequenceService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static com.scxd.gig.audit.enums.AuditBusinessType.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

/** 调试、维修主表各自保证单号唯一。详情先校验主单权限，再用业务域与单号还原事件归属。 */
@ExtendWith(MockitoExtension.class)
class OrderAuditTraceTest {

    private static final String OLD = "WO-20261222-003";
    private static final String NEW = "WO-20261222-009";
    private final BizEventRepository events = mock(BizEventRepository.class);
    @Spy private AuditService audit = new AuditService(events, mock(SequenceService.class), mock(CurrentOperatorService.class));
    @Mock private CurrentOperatorService current;
    @Mock private DebugOrderRepository orders;
    @Mock private DebugPrepRecordRepository preparations;
    @Mock private DebugDispatchRepository dispatches;
    @Mock private DebugFeedbackRepository feedbacks;
    @Mock private DebugRoundRepository rounds;
    @Mock private DebugDefectRepository defects;
    @Mock private AttachmentRepository attachments;
    @InjectMocks private DebugOrderService debug;

    @Test
    @DisplayName("B 车间调试单 003 保留准备及检验流水，A 车间同号维修事件只在维修过程链中出现")
    void historicalNumberSharedByTwoOrderTypes() {
        prepareDebugOrder(OLD, 2L);
        when(events.findByBusinessNoAndBusinessTypeInOrderByOccurredAtAscIdAsc(OLD, List.of(DEBUG, PREP, INSPECTION)))
                .thenReturn(List.of(event(DEBUG, OLD, "CREATE"), event(PREP, OLD, "CONFIRM"),
                        event(INSPECTION, OLD, "INSPECT")));
        when(events.findByBusinessNoAndBusinessTypeInOrderByOccurredAtAscIdAsc(OLD, List.of(REPAIR)))
                .thenReturn(List.of(event(REPAIR, OLD, "DISPATCH"), event(REPAIR, OLD, "ACCEPT")));
        assertThat(debug.detail(new DebugDetailCommand(OLD)).events()).extracting(AuditDTO::action)
                .containsExactly("CREATE", "CONFIRM", "INSPECT");
        assertThat(audit.trace(REPAIR, OLD)).extracting(AuditDTO::action).containsExactly("DISPATCH", "ACCEPT");
    }

    @Test
    @DisplayName("新单 009 首次打开和刷新均只按本单查询")
    void newOrderAndRefresh() {
        prepareDebugOrder(NEW, 2L);
        when(events.findByBusinessNoAndBusinessTypeInOrderByOccurredAtAscIdAsc(NEW, List.of(DEBUG, PREP, INSPECTION)))
                .thenReturn(List.of(event(DEBUG, NEW, "CREATE")));
        for (int i = 0; i < 2; i++) {
            assertThat(debug.detail(new DebugDetailCommand(NEW)).events()).extracting(AuditDTO::businessNo)
                    .containsExactly(NEW);
        }
    }

    @Test
    @DisplayName("非本车间主任打开详情时直接拒绝，不能读取该单任何事件")
    void unauthorizedWorkshop() {
        prepareDebugOrder(OLD, 1L);
        assertThatThrownBy(() -> debug.detail(new DebugDetailCommand(OLD))).isInstanceOf(ForbiddenException.class);
        verifyNoInteractions(events);
    }

    @Test
    @DisplayName("不接受空类型和非主单业务域，采购版本按自身单号单独查询")
    void unsupportedTypesCannotBroadenTrace() {
        assertThatThrownBy(() -> audit.trace(null, OLD)).isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> audit.trace(INSPECTION, OLD)).isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> audit.trace(DEBUG, " ")).isInstanceOf(ServiceException.class);
        verifyNoInteractions(events);
        audit.trace(PURCHASE, "PR-20261222-001");
        verify(events).findByBusinessNoAndBusinessTypeInOrderByOccurredAtAscIdAsc("PR-20261222-001", List.of(PURCHASE));
    }

    private void prepareDebugOrder(String no, Long workshopId) {
        when(current.current()).thenReturn(new OperatorContext(4L, "director", "04", "B 车间主任", 1L, 2L,
                Set.of(BizRole.WORKSHOP_DIRECTOR), "WEB", Set.of()));
        DebugOrder order = DebugOrder.pendingPrep(no, 1L, workshopId, 3L, 4L, "M", "机台",
                5L, "产品", 6L, "工序", "说明", null, null, 4L);
        when(orders.findByOrderNo(no)).thenReturn(Optional.of(order));
    }

    private BizEvent event(AuditBusinessType type, String no, String action) {
        return BizEvent.of("OP-" + action, AuditCommand.builder()
                .businessType(type).businessNo(no).action(action).build(), null);
    }
}
