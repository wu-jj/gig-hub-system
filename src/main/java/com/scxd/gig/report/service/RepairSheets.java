package com.scxd.gig.report.service;

import com.scxd.gig.repair.entity.*;
import com.scxd.gig.repair.enums.RepairConfirmResult;
import com.scxd.gig.repair.enums.RepairUrgency;
import com.scxd.gig.repair.service.RepairTimes;
import com.scxd.gig.report.dto.ReportSheet;

import java.util.List;
import java.util.Map;

import static com.scxd.gig.report.service.ReportValues.*;

/** 报修量由主表核对，轮次、原始待料和主修派工各自按单关联。 */
final class RepairSheets {
    private RepairSheets() {}

    static List<ReportSheet> build(List<RepairReport.Sample> rows, Map<Long, String> workers) {
        Sheet main = new Sheet("维修单", "维修单号", "车间", "对象类型", "对象名称", "对象编号", "机台编号", "机台名称", "工位",
                "故障类型", "故障描述", "紧急度", "当前主修", "状态", "派工人", "报修时间", "首轮接单", "首轮到岗",
                "期望修复", "确认成功", "返工次数", "纠错次数", "响应（分钟）", "已完工时（分钟）", "本轮暂估（分钟）",
                "修复周期（分钟）", "已结束待料（分钟）", "未结束待料暂估（分钟）", "停机开始", "停机结束", "停机（分钟）",
                "待料停机（分钟）", "关联维修单", "作废人编号", "作废时间", "作废原因", "时间异常");
        Sheet rounds = new Sheet("维修轮次", "维修单号", "轮次", "轮次原因", "到岗", "完工", "工时（分钟）",
                "请求验收", "实际验收人", "确认时间", "确认结果", "原因", "纠错说明", "关联轮次");
        Sheet waits = new Sheet("原始待料区间", "维修单号", "轮次", "采购单号", "开始", "结束", "恢复原因");
        Sheet workersSheet = new Sheet("主修派工", "维修单号", "轮次", "派次", "主修编号", "主修", "派出时间",
                "本人回执", "回执时间", "实际开工", "批次结束");
        for (var s : rows) {
            RepairOrder o = s.o();
            String no = o.getRepairNo();
            RepairTimes t = s.times();
            main.add(no, s.shop(), s.type(), o.getObjectName(), o.getObjectCode(), o.getMachineCode(), o.getMachineName(),
                    o.getStation(), o.getFaultType(), o.getFaultDescription(), o.getUrgency() == RepairUrgency.URGENT ? "紧急" : "一般",
                    s.employee(), s.status(), person(o.getDispatchedBy(), o.getDispatchedSnapshot()), o.getDispatchedAt(),
                    o.getAcceptedAt(), t.firstArrival(), o.getExpectedAt(), o.getDoneAt(), o.getReworkCount(), o.getCorrectionCount(),
                    t.response(), t.work(), t.ongoing(), t.cycle(), t.waitMinutes(), t.openWait(), o.getDowntimeStart(),
                    o.getDowntimeEnd(), t.downMinutes(), t.waitDownMinutes(), o.getRelatedRepairNo(), o.getVoidBy(), o.getVoidAt(),
                    o.getVoidReason(), t.anomaly());
            for (RepairRound r : s.rounds()) {
                String reason = switch (r.getReasonType()) {
                    case FIRST -> "首次";
                    case REWORK -> "返工";
                    case CORRECTION -> "纠错";
                };
                rounds.add(no, r.getRoundNo(), reason, r.getStartedAt(), r.getFinishedAt(), RepairTimes.duration(r.getStartedAt(), r.getFinishedAt()),
                        r.getConfirmRequestedAt(), person(r.getConfirmBy(), r.getConfirmSnapshot()), r.getConfirmAt(),
                        r.getConfirmResult() == null ? null : r.getConfirmResult() == RepairConfirmResult.SUCCESS ? "成功" : "返工",
                        r.getConfirmReason(), r.getCorrectionReason(), r.getRelatedRoundNo());
            }
            for (RepairWaitRecord w : s.waits()) {
                waits.add(no, w.getRoundNo(), w.getPurchaseNo(), w.getStartedAt(), w.getEndedAt(), w.getResumeReason());
            }
            for (RepairAssignment a : s.assignments()) {
                if (a.isHelper()) continue;
                String receipt = switch (a.getReceiptStatus()) {
                    case "ACCEPTED" -> "已承接";
                    case "DECLINED" -> "无法承接";
                    default -> "未回执";
                };
                workersSheet.add(no, a.getRoundNo(), a.getAssignmentNo(), a.getEmployeeId(), RepairReport.worker(workers, a.getEmployeeId()),
                        a.getAssignedAt(), receipt, a.getRespondedAt(), a.getStartedAt(), a.getEndedAt());
            }
        }
        return List.of(main.build(), rounds.build(), waits.build(), workersSheet.build());
    }
}
