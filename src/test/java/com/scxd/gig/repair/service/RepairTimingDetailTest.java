package com.scxd.gig.repair.service;

import com.scxd.gig.attachment.repository.AttachmentRepository;
import com.scxd.gig.audit.enums.AuditBusinessType;
import com.scxd.gig.audit.service.AuditService;
import com.scxd.gig.repair.access.RepairPurchaseGuard;
import com.scxd.gig.repair.access.RepairWorkflowAccess;
import com.scxd.gig.repair.command.RepairDetailCommand;
import com.scxd.gig.repair.dto.RepairOrderDetailDTO;
import com.scxd.gig.repair.dto.RepairRoundDTO;
import com.scxd.gig.repair.dto.RepairWaitRecordDTO;
import com.scxd.gig.repair.entity.RepairOrder;
import com.scxd.gig.repair.entity.RepairRound;
import com.scxd.gig.repair.entity.RepairWaitRecord;
import com.scxd.gig.repair.enums.RepairRoundReasonType;
import com.scxd.gig.repair.repository.RepairOrderRepository;
import com.scxd.gig.repair.repository.RepairRoundRepository;
import com.scxd.gig.repair.repository.RepairWaitRecordRepository;
import com.scxd.gig.security.authorization.BizRole;
import com.scxd.gig.security.authorization.CurrentOperatorService;
import com.scxd.gig.security.authorization.OperatorContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentMatchers;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.jpa.domain.Specification;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;
import static org.springframework.test.util.ReflectionTestUtils.setField;

/** 核对维修详情汇总与轮次、待料原始记录。异常历史时间只影响对应时长，不修改原单。 */
@ExtendWith(MockitoExtension.class)
class RepairTimingDetailTest {
    @Mock private CurrentOperatorService current;
    @Mock private RepairWorkflowAccess access;
    @Mock private ObjectProvider<RepairPurchaseGuard> purchaseGuard;
    @Mock private RepairWorkflowQueryService workflow;
    @Mock private RepairOrderRepository orders;
    @Mock private RepairRoundRepository rounds;
    @Mock private RepairWaitRecordRepository waits;
    @Mock private AttachmentRepository attachments;
    @Mock private AuditService audit;
    @InjectMocks private RepairOrderService service;

    private final RepairOrder order = RepairLifecycleTest.order();
    private final LocalDateTime start = order.getDispatchedAt();

    @Test
    @DisplayName("多轮工时含待料，重叠待料取并集，停机缺失不以维修时长代替")
    void completedTimeAndWaitUnion() {
        order.accept(start.plusMinutes(5));
        order.confirmRework(2);
        order.confirmSuccess(start.plusMinutes(105));
        var detail = detail(List.of(round(1, 15, 75), round(2, 80, 100)),
                List.of(waiting(30, 50), waiting(45, 60)));
        verify(audit).trace(AuditBusinessType.REPAIR, order.getRepairNo());
        var timing = detail.timing();
        assertThat(timing.responseMinutes()).isEqualTo(10L);
        assertThat(timing.repairMinutes()).isEqualTo(80L);
        assertThat(timing.waitMinutes()).isEqualTo(30L);
        assertThat(timing.cycleMinutes()).isEqualTo(105L);
        assertThat(timing.currentRoundElapsedMinutes()).isNull();
        assertThat(timing.downtimeMinutes()).isNull();
        assertThat(timing.abnormal()).isFalse();
        assertThat(timing.anomalies()).isEmpty();
    }

    @Test
    @DisplayName("倒置不足一分钟也返回空值，异常待料不抵消正常区间，原始时间仍可核查")
    void invertedValuesDoNotBecomeZeroOrOffsetValidWaits() {
        order.accept(start.plusMinutes(5).plusSeconds(1));
        order.confirmSuccess(start.minusSeconds(1));
        setField(order, "downtimeStart", start);
        setField(order, "downtimeEnd", start.minusSeconds(1));
        RepairRound round = round(1, 5, null);
        round.markFinished(round.getStartedAt().minusSeconds(1));
        RepairWaitRecord bad = waiting(40, null);
        setField(bad, "endedAt", bad.getStartedAt().minusMinutes(5));
        var detail = detail(List.of(round), List.of(waiting(10, 25), bad));
        var timing = detail.timing();
        assertThat(timing.abnormal()).isTrue();
        assertThat(String.join("，", timing.anomalies())).contains("首轮到岗", "完工", "待料", "停机", "报修");
        assertThat(timing.responseMinutes()).isNull();
        assertThat(timing.repairMinutes()).isNull();
        assertThat(timing.cycleMinutes()).isNull();
        assertThat(timing.downtimeMinutes()).isNull();
        assertThat(timing.waitMinutes()).isEqualTo(15L);
        assertThat(detail.rounds().get(0).repairMinutes()).isNull();
        assertThat(detail.rounds().get(0).finishedAt()).isEqualTo(round.getFinishedAt());
        assertThat(detail.waitRecords().get(detail.waitRecords().size() - 1).minutes()).isNull();
        assertThat(detail.waitRecords().get(detail.waitRecords().size() - 1).endedAt()).isEqualTo(bad.getEndedAt());
    }

    @Test
    @DisplayName("已终结单保留未关闭区间标记，不继续累计轮次或待料暂估")
    void terminalOrderDoesNotAccumulateEstimates() {
        order.accept(start);
        order.confirmSuccess(start.plusHours(1));
        var detail = detail(List.of(round(1, 10, null)), List.of(waiting(15, null)));
        assertThat(detail.timing().abnormal()).isTrue();
        assertThat(detail.timing().hasOpenWait()).isTrue();
        assertThat(detail.timing().openWaitMinutes()).isNull();
        assertThat(detail.timing().currentRoundElapsedMinutes()).isNull();
        assertThat(detail.rounds().get(0).inProgress()).isFalse();
        assertThat(detail.rounds().get(0).elapsedMinutes()).isNull();
        assertThat(detail.waitRecords().get(0).minutes()).isNull();
    }

    @Test
    @DisplayName("当前轮与已完轮分开，未结束待料扣除和已结束待料重叠的部分")
    void ongoingEstimatesAreSeparate() {
        order.accept(start);
        order.confirmRework(2);
        var active = round(2, 30, null);
        var open = waiting(45, null);
        LocalDateTime now = start.plusHours(1);
        var timing = RepairTimes.of(order, List.of(round(1, 5, 25), active), List.of(waiting(35, 50), open), now);
        assertThat(timing.work()).isEqualTo(20L);
        assertThat(timing.ongoing()).isEqualTo(30L);
        assertThat(timing.waitMinutes()).isEqualTo(15L);
        assertThat(timing.openWait()).isEqualTo(10L);
        assertThat(RepairRoundDTO.of(active, now).elapsedMinutes()).isEqualTo(30L);
        assertThat(RepairWaitRecordDTO.of(open, now).minutes()).isEqualTo(15L);
    }

    @Test
    @DisplayName("未来开始和缺少开始时间均不产生暂估，真实零分钟保留")
    void invalidEstimatesAndActualZeroAreDistinct() {
        assertThat(RepairRoundDTO.of(round(1, 1, null), start).elapsedMinutes()).isNull();
        assertThat(RepairWaitRecordDTO.of(waiting(1, null), start).minutes()).isNull();
        var missing = waiting(0, 10);
        setField(missing, "startedAt", null);
        assertThat(RepairWaitRecordDTO.of(missing, start).minutes()).isNull();
        assertThat(RepairRoundDTO.of(round(1, 0, 0), start).repairMinutes()).isZero();
        assertThat(RepairWaitRecordDTO.of(waiting(0, 0), start).minutes()).isZero();
    }

    private RepairOrderDetailDTO detail(List<RepairRound> history, List<RepairWaitRecord> intervals) {
        OperatorContext operator = new OperatorContext(4L, "director", "04", "主任", 1L, 2L,
                Set.of(BizRole.WORKSHOP_DIRECTOR), "WEB", Set.of(100208L));
        when(current.current()).thenReturn(operator);
        when(access.readable(operator)).thenReturn((root, query, builder) -> builder.conjunction());
        when(orders.findOne(ArgumentMatchers.<Specification<RepairOrder>>any())).thenReturn(Optional.of(order));
        when(rounds.findByRepairNoOrderByRoundNoAsc(order.getRepairNo())).thenReturn(history);
        when(waits.findByRepairNoOrderByStartedAtAscIdAsc(order.getRepairNo())).thenReturn(intervals);
        when(workflow.detailView(eq(order), eq(operator), anyBoolean()))
                .thenReturn(new RepairWorkflowQueryService.WorkflowView(List.of(), List.of(), List.of(), null));
        when(access.detailActions(order, List.of(), null)).thenCallRealMethod();
        return service.detail(new RepairDetailCommand(order.getRepairNo()));
    }

    private RepairRound round(int number, int from, Integer to) {
        RepairRound round = RepairRound.of(order.getRepairNo(), number,
                number == 1 ? RepairRoundReasonType.FIRST : RepairRoundReasonType.REWORK, null, null, "op");
        round.markArrived(start.plusMinutes(from));
        if (to != null) round.markFinished(start.plusMinutes(to));
        return round;
    }

    private RepairWaitRecord waiting(int from, Integer to) {
        RepairWaitRecord record = RepairWaitRecord.of(order.getRepairNo(), 1, null, start.plusMinutes(from), 3L, "op");
        if (to != null) record.end(start.plusMinutes(to), 3L, null);
        return record;
    }
}
