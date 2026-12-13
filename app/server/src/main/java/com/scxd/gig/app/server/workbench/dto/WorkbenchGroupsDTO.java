package com.scxd.gig.app.server.workbench.dto;

import java.time.LocalDate;
import java.util.List;

/** 主任工作台的日期分组及本车间待办摘要。 */
public record WorkbenchGroupsDTO(long total, List<DateGroup> groups, long waitAcceptCount, long waitInspectCount,
                                 long prepCount, long activeCount) {

    public WorkbenchGroupsDTO(long total, List<DateGroup> groups, long waitAcceptCount, long waitInspectCount) {
        this(total, groups, waitAcceptCount, waitInspectCount, 0, 0);
    }

    /** 每日组数按当前列表筛选计算。 */
    public record DateGroup(LocalDate date, long count) {
    }
}
