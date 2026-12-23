package com.scxd.gig.debug.entity;

import com.scxd.gig.debug.enums.DebugOrderStatus;
import com.scxd.gig.debug.enums.PreparationStatus;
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
 * 程序调试单主单。
 *
 * <p>只计单数，不含产品件数字段，也不以照片张数、程序数量或检验轮次替代单数。
 * 状态流转只能通过领域方法完成，不提供任意赋值入口：
 * 已提交内容只允许合法追加或作废，不允许覆盖或删除。</p>
 *
 * <p>首次派单时间一经写入不再覆盖：原单重派、跨日重派都不改变统计归属，
 * 最近派单时间另存，二者不互相替代。</p>
 */
@Getter
@Entity
@Table(name = "debug_order")
public class DebugOrder {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 32)
    private String orderNo;

    @Column(nullable = false)
    private Long factoryId;

    @Column(nullable = false)
    private Long workshopId;

    private Long lineId;

    @Column(nullable = false)
    private Long machineId;

    /**
     * 机台号快照，用于照片水印与历史展示；台账改名不覆盖历史单据。
     */
    @Column(nullable = false, length = 32)
    private String machineCode;

    @Column(length = 100)
    private String machineName;

    @Column(nullable = false)
    private Long productId;

    @Column(nullable = false, length = 100)
    private String productModel;

    @Column(nullable = false)
    private Long processId;

    @Column(nullable = false, length = 100)
    private String processName;

    @Column(length = 1000)
    private String programDescription;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private PreparationStatus preparationStatus;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private DebugOrderStatus status;

    private Long currentAssigneeId;

    @Column(length = 200)
    private String assigneeSnapshot;

    /**
     * 首次派单时间，统计归属；重派不覆盖。
     */
    private LocalDateTime firstDispatchedAt;

    private LocalDateTime latestDispatchedAt;

    @Column(nullable = false)
    private Integer currentDispatchNo = 0;

    @Column(nullable = false)
    private Integer currentRoundNo = 1;

    /**
     * 有效不合格导致的返工次数；准备不足反馈不计入。
     */
    @Column(nullable = false)
    private Integer reworkCount = 0;

    /**
     * 误判纠错次数，与返工次数分开统计。
     */
    @Column(nullable = false)
    private Integer correctionCount = 0;

    private LocalDateTime expectedAt;

    @Column(length = 1000)
    private String remark;

    private LocalDateTime completedAt;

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

    protected DebugOrder() {
    }

    /** 工位照上传与送检都以主单机台号快照为准，台账后续改名不影响凭证。 */
    public boolean matchesStationCode(String code) {
        return machineCode != null && !machineCode.isBlank() && code != null && machineCode.trim().equals(code.trim());
    }

    /**
     * 保存待准备：生成单号并固化本次任务内容，不产生派单时间。
     */
    public static DebugOrder pendingPrep(String orderNo,
                                         Long factoryId,
                                         Long workshopId,
                                         Long lineId,
                                         Long machineId,
                                         String machineCode,
                                         String machineName,
                                         Long productId,
                                         String productModel,
                                         Long processId,
                                         String processName,
                                         String programDescription,
                                         LocalDateTime expectedAt,
                                         String remark,
                                         Long operatorId) {
        LocalDateTime now = TimeUtil.now();
        DebugOrder order = new DebugOrder();
        order.orderNo = orderNo;
        order.factoryId = factoryId;
        order.workshopId = workshopId;
        order.lineId = lineId;
        order.machineId = machineId;
        order.machineCode = machineCode;
        order.machineName = machineName;
        order.productId = productId;
        order.productModel = productModel;
        order.processId = processId;
        order.processName = processName;
        order.programDescription = programDescription;
        order.preparationStatus = PreparationStatus.UNFINISHED;
        order.status = DebugOrderStatus.PENDING_PREP;
        order.currentDispatchNo = 0;
        order.currentRoundNo = 1;
        order.reworkCount = 0;
        order.correctionCount = 0;
        order.expectedAt = expectedAt;
        order.remark = remark;
        order.createdBy = operatorId;
        order.createdTime = now;
        order.updatedBy = operatorId;
        order.updatedTime = now;
        return order;
    }

    /**
     * 追加一次准备确认结果。历史确认由 debug_prep_record 保留，此处只更新当前结果。
     */
    public void confirmPreparation(PreparationStatus result) {
        this.preparationStatus = result;
    }

    /**
     * 产生新的派发批次。首次派发写入首次派单时间，后续重派保留首次时间。
     */
    public void dispatch(int dispatchNo, Long assigneeId, String snapshot, LocalDateTime dispatchedAt) {
        this.currentDispatchNo = dispatchNo;
        this.currentAssigneeId = assigneeId;
        this.assigneeSnapshot = snapshot;
        this.latestDispatchedAt = dispatchedAt;
        if (null == this.firstDispatchedAt) {
            this.firstDispatchedAt = dispatchedAt;
        }
        this.status = DebugOrderStatus.WAIT_ACCEPT;
    }

    /**
     * 接单：首轮进入调试中，原有返工轮或纠错轮进入返工中。
     */
    public void accept(DebugOrderStatus nextStatus) {
        this.status = nextStatus;
    }

    /**
     * 现场准备不足反馈后回到待准备，当前有效准备结果为未完成；
     * 此前已完成的确认作为历史保留，当前派发批次停止继续送检。
     */
    public void backToPendingPrep() {
        this.status = DebugOrderStatus.PENDING_PREP;
        this.preparationStatus = PreparationStatus.UNFINISHED;
    }

    /**
     * 提交送检。
     */
    public void submitForInspect() {
        this.status = DebugOrderStatus.WAIT_INSPECT;
    }

    /**
     * 检验不合格：结束本轮并新增返工轮。
     */
    public void startRework(int nextRoundNo) {
        this.currentRoundNo = nextRoundNo;
        this.reworkCount = this.reworkCount + 1;
        this.status = DebugOrderStatus.REWORKING;
    }

    /**
     * 误判纠错：追加新轮，旧结论保留，纠错次数单独统计。
     */
    public void startCorrection(int nextRoundNo, DebugOrderStatus nextStatus) {
        this.currentRoundNo = nextRoundNo;
        this.correctionCount = this.correctionCount + 1;
        this.status = nextStatus;
    }

    /**
     * 检验合格：结单并记录完成时间。
     */
    public void complete(LocalDateTime completedAt) {
        this.status = DebugOrderStatus.QUALIFIED;
        this.completedAt = completedAt;
    }

    /**
     * 作废：原因必填，原内容与历轮记录全部保留。
     */
    public void voidOrder(String reason, Long operatorId, LocalDateTime voidAt) {
        this.status = DebugOrderStatus.VOIDED;
        this.voidReason = reason;
        this.voidBy = operatorId;
        this.voidAt = voidAt;
    }

    public void touch(Long operatorId, LocalDateTime time) {
        this.updatedBy = operatorId;
        this.updatedTime = time;
    }
}
