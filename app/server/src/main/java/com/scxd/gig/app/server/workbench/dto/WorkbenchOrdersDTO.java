package com.scxd.gig.app.server.workbench.dto;

import java.time.LocalDateTime;
import java.util.List;

/** 日期组内的工单摘要和续查游标。 */
public record WorkbenchOrdersDTO(List<Order> items, String nextCursor) {

    /** 调试和维修列表共用的工单卡片字段。 */
    public record Order(String type, String orderNo, String status, LocalDateTime groupedAt, String groupDateSource,
                        String machineCode, String machineName, String productModel, String processName,
                        String objectName, String faultDescription, String assigneeSnapshot) {
    }
}
