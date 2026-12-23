package com.scxd.gig.repair.entity;

import com.scxd.gig.exception.BusinessConflictException;
import com.scxd.gig.repair.enums.AssignType;
import com.scxd.gig.repair.enums.RepairObjectType;
import com.scxd.gig.repair.enums.RepairOrderStatus;
import com.scxd.gig.repair.enums.RepairUrgency;
import com.scxd.gig.util.TimeUtil;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.Getter;

import java.time.LocalDateTime;

/**
 * 维修单主单。
 *
 * <p>设备与检具复用同一状态机，区别只在报修对象类型与水印内容。
 * 状态流转只能通过领域方法完成，不提供任意赋值入口：
 * 已提交内容只允许合法追加或作废，不允许覆盖或删除。</p>
 *
 * <p>状态与「是否已到岗」「是否已拍完工照」分别保存：
 * 不得根据「维修中」推断到岗时间，也不得把完工照上传等同于主任确认成功。</p>
 */
@Getter
@Entity
@Table(name = "repair_order")
public class RepairOrder {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 32)
    private String repairNo;

    @Column(nullable = false)
    private Long factoryId;

    @Column(nullable = false)
    private Long workshopId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private RepairObjectType objectType;

    private Long machineId;

    /**
     * 机台号或检具所在工位快照，作为照片水印内容；台账改名不覆盖历史单据。
     */
    @Column(length = 32)
    private String machineCode;

    @Column(length = 100)
    private String machineName;

    private Long fixtureAssetId;

    @Column(nullable = false, length = 100)
    private String objectName;

    @Column(length = 100)
    private String objectCode;

    @Column(length = 100)
    private String station;

    @Column(nullable = false, length = 1000)
    private String faultDescription;

    @Column(length = 32)
    private String faultType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private RepairUrgency urgency = RepairUrgency.NORMAL;

    private LocalDateTime expectedAt;

    @Column(length = 1000)
    private String remark;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private AssignType assignType;

    /** 交接后至再次派出前允许没有主修。 */
    private Long assigneeId;

    /** 主修当前批次，不指向任何协作批次。 */
    private Long currentAssignmentId;

    /** 本单当前待处理的责任领导，与原派单人独立。 */
    private Long currentHandlerId;

    /** 仅业务状态变化时更新，查看详情、转交待办不延后超时点。 */
    private LocalDateTime statusChangedAt;

    private Integer escalationLevel = 0;

    /** 关联原单，例如复发故障或重复报修。 */
    @Column(length = 32)
    private String relatedRepairNo;

    @Column(length = 200)
    private String assigneeSnapshot;

    /**
     * 报修派工时间，同时作为本维修单的统计归属时间。
     */
    @Column(nullable = false)
    private LocalDateTime dispatchedAt;

    @Column(nullable = false)
    private Long dispatchedBy;

    @Column(length = 200)
    private String dispatchedSnapshot;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private RepairOrderStatus status;

    @Column(nullable = false)
    private Integer currentRoundNo = 1;

    /**
     * 主任退回导致的返工次数。
     */
    @Column(nullable = false)
    private Integer reworkCount = 0;

    /**
     * 误确认纠错次数，与返工次数分开统计。
     */
    @Column(nullable = false)
    private Integer correctionCount = 0;

    /**
     * 首轮接单时间，响应时长起点；返工轮由原维修员继续，无需重新接单。
     */
    private LocalDateTime acceptedAt;

    /**
     * 主任确认成功时间，修复周期终点。
     */
    private LocalDateTime doneAt;

    /**
     * 独立停机起止，不得用维修工时替代；采集角色与依据见需求待确认项 Q-08。
     */
    private LocalDateTime downtimeStart;

    private LocalDateTime downtimeEnd;

    @Column(length = 1000)
    private String voidReason;

    private Long voidBy;

    private LocalDateTime voidAt;

    /**
     * 业务版本乐观锁：每次成功状态动作递增，用于识别过期操作。
     */
    @Version
    @Column(nullable = false)
    private Integer businessVersion = 0;

    @Column(updatable = false)
    private Long createdBy;

    @Column(updatable = false)
    private LocalDateTime createdTime;

    private Long updatedBy;

    private LocalDateTime updatedTime;

    protected RepairOrder() {
    }

    /**
     * 发布报修派工：生成单号、固化故障信息与被派维修员，直接进入待接单。
     */
    public static RepairOrder dispatched(String repairNo,
                                         Long factoryId,
                                         Long workshopId,
                                         RepairObjectType objectType,
                                         Long machineId,
                                         String machineCode,
                                         String machineName,
                                         Long fixtureAssetId,
                                         String objectName,
                                         String objectCode,
                                         String station,
                                         String faultDescription,
                                         String faultType,
                                         RepairUrgency urgency,
                                         LocalDateTime expectedAt,
                                         String remark,
                                         AssignType assignType,
                                         Long assigneeId,
                                         String assigneeSnapshot,
                                         Long dispatchedBy,
                                         String dispatchedSnapshot,
                                         LocalDateTime dispatchedAt) {
        RepairOrder order = new RepairOrder();
        order.repairNo = repairNo;
        order.factoryId = factoryId;
        order.workshopId = workshopId;
        order.objectType = objectType;
        order.machineId = machineId;
        order.machineCode = machineCode;
        order.machineName = machineName;
        order.fixtureAssetId = fixtureAssetId;
        order.objectName = objectName;
        order.objectCode = objectCode;
        order.station = station;
        order.faultDescription = faultDescription;
        order.faultType = faultType;
        order.urgency = null == urgency ? RepairUrgency.NORMAL : urgency;
        order.expectedAt = expectedAt;
        order.remark = remark;
        order.assignType = assignType;
        order.assigneeId = assigneeId;
        order.assigneeSnapshot = assigneeSnapshot;
        order.dispatchedAt = dispatchedAt;
        order.dispatchedBy = dispatchedBy;
        order.dispatchedSnapshot = dispatchedSnapshot;
        order.status = RepairOrderStatus.WAIT_ACCEPT;
        order.statusChangedAt = dispatchedAt;
        order.currentRoundNo = 1;
        order.reworkCount = 0;
        order.correctionCount = 0;
        order.createdBy = dispatchedBy;
        order.createdTime = TimeUtil.now();
        order.updatedBy = dispatchedBy;
        order.updatedTime = order.createdTime;
        return order;
    }

    /**
     * 接单：只记录接受时间，到岗时间仍为空。
     */
    public void accept(LocalDateTime acceptedAt) {
        this.status = RepairOrderStatus.ACCEPTED;
        this.statusChangedAt = acceptedAt;
        if (null == this.acceptedAt) {
            this.acceptedAt = acceptedAt;
        }
    }

    /** 到岗照确认和旧版手动开工共用批次流转，改派前未结束的待料仍需单独处理。 */
    public void startRepair(RepairAssignment assignment, boolean waiting, LocalDateTime now) {
        if (!status.awaitingStart()) {
            throw new BusinessConflictException("当前状态不能开工，请刷新维修单");
        }
        assignment.start(now, false);
        transition(waiting ? RepairOrderStatus.PURCHASING : RepairOrderStatus.REPAIRING, null, now);
    }

    /**
     * 发起采购申请：维修暂停等待物料。
     */
    public void startPurchasing() {
        this.status = RepairOrderStatus.PURCHASING;
    }

    /**
     * 物料领用或说明原因后恢复维修。
     */
    public void resumeRepairing() {
        this.status = RepairOrderStatus.REPAIRING;
    }

    /**
     * 维修员明确请求主任到场确认。
     */
    public void requestConfirm() {
        this.status = RepairOrderStatus.WAIT_CONFIRM;
    }

    /**
     * 主任确认维修成功：结单并记录确认成功时间。
     */
    public void confirmSuccess(LocalDateTime doneAt) {
        this.status = RepairOrderStatus.SUCCESS;
        this.doneAt = doneAt;
    }

    /**
     * 主任确认不能运行：保留本轮并追加新轮，返工次数递增。
     */
    public void confirmRework(int nextRoundNo) {
        this.currentRoundNo = nextRoundNo;
        this.reworkCount = this.reworkCount + 1;
        this.status = RepairOrderStatus.REWORKING;
    }

    /**
     * 误确认纠错：追加新轮，旧结论保留，纠错次数单独统计。
     */
    public void startCorrection(int nextRoundNo, RepairOrderStatus nextStatus) {
        this.currentRoundNo = nextRoundNo;
        this.correctionCount = this.correctionCount + 1;
        this.doneAt = null;
        this.status = nextStatus;
    }

    /**
     * 作废：原因必填，原记录与采购全部保留。
     */
    public void voidOrder(String reason, Long operatorId, LocalDateTime voidAt) {
        this.status = RepairOrderStatus.VOIDED;
        this.voidReason = reason;
        this.voidBy = operatorId;
        this.voidAt = voidAt;
    }

    /** 关联原单仅在创建或作废时设置，防止修改历史关联。 */
    public void relate(String originalNo) {
        if (relatedRepairNo != null && !relatedRepairNo.equals(originalNo)) {
            throw new BusinessConflictException("已关联其他维修单，不能覆盖");
        }
        this.relatedRepairNo = originalNo;
    }

    /** 绑定新主修批次。原派工时间、原派工人以及首轮接单时间保持不变。 */
    public void assign(RepairAssignment assignment, String snapshot) {
        this.currentAssignmentId = assignment.getId();
        this.assigneeId = assignment.getEmployeeId();
        this.assigneeSnapshot = snapshot;
    }

    /** 交接立即解除原人员的写权限，等待主任另派。 */
    public void release() {
        this.currentAssignmentId = null;
        this.assigneeId = null;
        this.assigneeSnapshot = null;
    }

    /** 维修员或经办领导发生新的有效状态动作，重新计算本阶段的升级层级。 */
    public void transition(RepairOrderStatus status, Long handlerId, LocalDateTime now) {
        this.status = status;
        this.statusChangedAt = now;
        this.currentHandlerId = handlerId;
        this.escalationLevel = 0;
    }

    /** 超时转交才增加上报层级。原来无人经办时，补齐当班负责人仍属于当前层级。 */
    public void escalate(Long handlerId) {
        if (currentHandlerId != null) {
            this.escalationLevel = (escalationLevel == null ? 0 : escalationLevel) + 1;
        }
        this.currentHandlerId = handlerId;
    }

    /** 暂无合法接替人时撤销旧经办权，不增加升级层级，也不改变待验收等业务状态。 */
    public void clearHandler() {
        this.currentHandlerId = null;
    }

    public void touch(Long operatorId, LocalDateTime time) {
        this.updatedBy = operatorId;
        this.updatedTime = time;
    }
}
