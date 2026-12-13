package com.scxd.gig.repair.service;

import com.scxd.gig.repair.entity.RepairOrder;
import com.scxd.gig.repair.entity.RepairRound;
import com.scxd.gig.repair.entity.RepairWaitRecord;
import com.scxd.gig.repair.enums.RepairOrderStatus;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;

/**
 * 维修时长以原始业务时间计算。响应、各轮工时、周期、待料和停机分别判断有效性。
 * 轮次工时按轮截取整分钟，待料和停机先合并区间再换算，不能从维修工时扣除待料。
 */
public record RepairTimes(LocalDateTime firstArrival, Long response, Long work, Long ongoing, Long cycle,
                          Long waitMinutes, Long openWait, List<Span> downtime, List<Span> waitingDown,
                          List<String> anomalies) {

    public record Span(LocalDateTime from, LocalDateTime to) {}

    /** 先比较原始时间，倒置不足一分钟也不能截断成有效的零分钟。 */
    public static Long duration(LocalDateTime start, LocalDateTime end) {
        return start == null || end == null || end.isBefore(start) ? null : Duration.between(start, end).toMinutes();
    }

    public static boolean inverted(LocalDateTime start, LocalDateTime end) {
        return start != null && end != null && end.isBefore(start);
    }

    public static RepairTimes of(RepairOrder order, List<RepairRound> rounds, List<RepairWaitRecord> waits, LocalDateTime asOf) {
        boolean success = order.getStatus() == RepairOrderStatus.SUCCESS;
        boolean active = !order.getStatus().isTerminal();
        Set<String> errors = new LinkedHashSet<>();
        Map<Integer, RepairRound> unique = new TreeMap<>();
        for (var round : rounds) unique.putIfAbsent(round.getRoundNo(), round);
        LocalDateTime arrival = unique.containsKey(1) ? unique.get(1).getStartedAt() : null;
        Long response = duration(order.getAcceptedAt(), arrival);
        if (inverted(order.getDispatchedAt(), order.getAcceptedAt())) errors.add("报修与接单时间倒置");
        if (inverted(order.getAcceptedAt(), arrival)) errors.add("接单与首轮到岗时间倒置");
        if (success && (arrival == null || order.getAcceptedAt() == null)) errors.add("缺少首轮接单或到岗时间");
        Long cycle = success ? duration(order.getDispatchedAt(), order.getDoneAt()) : null;
        if (success && cycle == null) errors.add(order.getDoneAt() == null ? "缺少成功确认时间" : "确认早于报修");

        long sum = 0;
        int finished = 0;
        Long ongoing = null;
        for (RepairRound r : unique.values()) {
            if (r.getRoundNo() < 1 || r.getRoundNo() > order.getCurrentRoundNo()) {
                errors.add("维修轮次超出范围");
                continue;
            }
            String prefix = "第" + r.getRoundNo() + "轮";
            LocalDateTime start = r.getStartedAt();
            LocalDateTime end = r.getFinishedAt();
            Long elapsed = duration(start, end);
            if (elapsed != null) {
                sum += elapsed;
                finished++;
            } else if (inverted(start, end)) {
                errors.add(prefix + "到岗完工时间倒置");
            } else if (active && r.getRoundNo().equals(order.getCurrentRoundNo()) && end == null && start != null) {
                ongoing = duration(start, asOf);
                if (ongoing == null) errors.add(prefix + "到岗晚于查询时间");
            } else if (end != null || success || r.getConfirmAt() != null || r.getRoundNo() < order.getCurrentRoundNo()) {
                errors.add(prefix + "工时起止不完整");
            }
            if (inverted(end, r.getConfirmRequestedAt()) || inverted(r.getConfirmRequestedAt(), r.getConfirmAt())
                    || inverted(end, r.getConfirmAt())) errors.add(prefix + "完工或验收时间倒置");
        }
        boolean complete = finished == order.getCurrentRoundNo() && unique.size() == finished
                && !unique.isEmpty() && unique.keySet().stream().allMatch(n -> n >= 1 && n <= order.getCurrentRoundNo());
        if (success && !complete) errors.add("成功单轮次工时不完整");
        Long work = finished == 0 || success && !complete ? null : Long.valueOf(sum);

        List<Span> closed = new ArrayList<>();
        List<Span> open = new ArrayList<>();
        for (RepairWaitRecord wait : waits) {
            LocalDateTime from = wait.getStartedAt(), to = wait.getEndedAt();
            if (from == null || inverted(from, to)) errors.add("待料缺少开始时间或时间倒置");
            else if (to != null) closed.add(new Span(from, to));
            else if (!active || from.isAfter(asOf)) errors.add("待料未结束或开始晚于查询时间");
            else open.add(new Span(from, asOf));
        }
        Duration closedDuration = unionDuration(closed);
        Long waitMinutes = closed.isEmpty() ? null : closedDuration.toMinutes();
        List<Span> combined = new ArrayList<>(closed);
        combined.addAll(open);
        Long openWait = open.isEmpty() ? null : unionDuration(combined).minus(closedDuration).toMinutes();

        List<Span> down = List.of();
        List<Span> overlap = new ArrayList<>();
        LocalDateTime start = order.getDowntimeStart(), end = order.getDowntimeEnd();
        if (inverted(start, end)) errors.add("停机时间倒置");
        else if (start != null && end != null) {
            down = List.of(new Span(start, end));
            for (Span span : closed) {
                LocalDateTime left = span.from.isAfter(start) ? span.from : start;
                LocalDateTime right = span.to.isBefore(end) ? span.to : end;
                if (left.isBefore(right)) overlap.add(new Span(left, right));
            }
        } else if ((start == null) != (end == null)) errors.add("停机起止不完整");
        return new RepairTimes(arrival, response, work, ongoing, cycle, waitMinutes, openWait, down,
                List.copyOf(overlap), List.copyOf(errors));
    }

    /** 一个机台或一张工单内取并集。重叠、包含与首尾相接的区间均只计一次。 */
    public static long minutesOf(List<Span> spans) {
        return unionDuration(spans).toMinutes();
    }

    private static Duration unionDuration(List<Span> spans) {
        if (spans.isEmpty()) return Duration.ZERO;
        var sorted = spans.stream().sorted(Comparator.comparing(Span::from)).toList();
        LocalDateTime start = sorted.get(0).from, end = sorted.get(0).to;
        Duration total = Duration.ZERO;
        for (Span next : sorted) {
            if (next.from.isAfter(end)) {
                total = total.plus(Duration.between(start, end));
                start = next.from;
            }
            if (next.to.isAfter(end)) end = next.to;
        }
        return total.plus(Duration.between(start, end));
    }

    public Long downMinutes() { return downtime.isEmpty() ? null : minutesOf(downtime); }
    public Long waitDownMinutes() { return downtime.isEmpty() ? null : minutesOf(waitingDown); }
    public String anomaly() { return anomalies.isEmpty() ? null : String.join("，", anomalies); }
}
