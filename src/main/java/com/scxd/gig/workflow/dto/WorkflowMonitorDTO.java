package com.scxd.gig.workflow.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 车间在同一查询时点的人员与异常快照。班次和业务状态不代表实际出勤或在线。
 */
@Schema(description = "车间领导管理快照")
public record WorkflowMonitorDTO(
        @Schema(description = "车间标识") Long workshopId,
        @Schema(description = "车间名称") String workshopName,
        @Schema(description = "服务端查询时刻，等待时长以此为准") LocalDateTime asOf,
        @Schema(description = "本车间启用的业务人员") List<Person> people,
        @Schema(description = "待关注的维修事项，同一工单可包含多项") List<Issue> issues
) {
    /** 一人多单时按声明顺序选择首要状态，无在办任务时再按班次区分。 */
    @Schema(description = "在处理、需协调、待响应、班内无在办、非当班或未排班")
    public enum State { WORKING, BLOCKED, WAITING, IDLE, OFF_SHIFT, UNSCHEDULED }

    /** 人员按账号去重，保留所有业务岗位和关联任务。 */
    @Schema(name = "WorkflowMonitorPerson", description = "人员当班及在办情况")
    public record Person(
            @Schema(description = "人员标识") Long userId,
            @Schema(description = "人员称呼") String name,
            @Schema(description = "业务岗位名称") List<String> roles,
            @Schema(description = "班次或请假、代班等说明") String shiftLabel,
            @Schema(description = "本次班次开始时间，未排班时为空") LocalDateTime shiftStart,
            @Schema(description = "本次班次结束时间，跨日使用实际日期") LocalDateTime shiftEnd,
            @Schema(description = "按排班当前是否当班") boolean onShift,
            @Schema(description = "当前首要工作状态") State state,
            @Schema(description = "关联任务，跨车间支援仅保留协作状态") List<Task> tasks
    ) {}

    /** 任务入口仅用于导航，实际访问与办理权限由原业务模块再次核对。 */
    @Schema(name = "WorkflowMonitorTask", description = "人员关联任务")
    public record Task(
            @Schema(description = "业务类型，调试 DEBUG、维修 REPAIR 或采购 PURCHASE") String bizType,
            @Schema(description = "业务单号，无权查看的外车间协作不提供单号") String bizNo,
            @Schema(description = "任务摘要") String summary,
            @Schema(description = "本人在此任务中的职责") String role,
            @Schema(description = "当前处理状态") String status,
            @Schema(description = "状态起始时间，无法确认时为空") LocalDateTime since,
            @Schema(description = "是否可进入原单详情") boolean canOpen
    ) {}

    /** 逾期与上报分别标记。下一次重查时间不代表当前事项开始时间。 */
    @Schema(name = "WorkflowMonitorIssue", description = "维修待关注事项")
    public record Issue(
            @Schema(description = "事项唯一键，由单号、事项类型和来源编号组成") String key,
            @Schema(description = "维修单号") String repairNo,
            @Schema(description = "维修对象及故障摘要") String summary,
            @Schema(description = "关注事项类型，如交接、协助、待验收") String type,
            @Schema(description = "维修主单状态编码") String status,
            @Schema(description = "关联员工称呼") String employeeName,
            @Schema(description = "当前有效经办人标识，缺少经办人时为空") Long handlerId,
            @Schema(description = "当前经办人称呼") String handlerName,
            @Schema(description = "本事项开始时间") LocalDateTime since,
            @Schema(description = "下一次计划触发或重查时间") LocalDateTime deadline,
            @Schema(description = "上报层级，零表示尚未上报") int level,
            @Schema(description = "是否接单超时或当前经办已逾期") boolean overdue,
            @Schema(description = "是否可进入维修详情") boolean canOpen
    ) {}
}
