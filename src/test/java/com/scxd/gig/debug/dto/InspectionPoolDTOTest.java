package com.scxd.gig.debug.dto;

import com.scxd.gig.debug.entity.DebugOrder;
import com.scxd.gig.debug.entity.DebugRound;
import com.scxd.gig.debug.enums.RoundReasonType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class InspectionPoolDTOTest {

    private final DebugOrder order = DebugOrder.pendingPrep("D1", 1L, 2L, 3L, 4L, "M01", "机床",
            5L, "P8", 6L, "车削", "程序", null, null, 7L);
    private final DebugRound round = DebugRound.of("D1", 2, 2, RoundReasonType.REWORK, null, null, 1, "OP2");

    @Test
    @DisplayName("跨日重派后按本轮送检时间分组，保留首次派单日期供追溯")
    void retainsBothSubmissionAndOriginalDispatchDate() {
        LocalDateTime first = LocalDateTime.of(2026, 12, 10, 23, 50);
        order.dispatch(1, 8L, "调试甲", first);
        order.dispatch(2, 9L, "调试乙", first.plusHours(1));
        order.startRework(2);
        order.submitForInspect();
        round.submit(2, 9L, "调试乙", first.plusDays(2), "已调试");
        round.claim(10L, "检验员", first.plusDays(2).plusMinutes(5));

        InspectionPoolDTO row = InspectionPoolDTO.of(round, order, 10L);
        assertThat(row.dispatchDate()).isEqualTo(first.toLocalDate());
        assertThat(row.submittedAt()).isEqualTo(first.plusDays(2));
        assertThat(row.claimState()).isEqualTo("MINE");
    }

    @Test
    @DisplayName("缺少首次派单时间不以创建日期或送检日期代替")
    void missingDispatchTimeStaysUnknown() {
        round.submit(2, 9L, "调试乙", LocalDateTime.of(2026, 12, 11, 8, 15), "送检");
        assertThat(InspectionPoolDTO.of(round, order, 10L).dispatchDate()).isNull();
    }
}
