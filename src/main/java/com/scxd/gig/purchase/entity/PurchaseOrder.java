package com.scxd.gig.purchase.entity;

import com.scxd.gig.purchase.enums.PurchaseApprovalResult;
import com.scxd.gig.purchase.enums.PurchaseOrderStatus;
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
 * 采购申请版本单。
 *
 * <p>同一采购组（group_no）可存在多个版本：驳回后重提递增版本号并关联上一已驳回版本，
 * 原版本的明细、审批决定与驳回原因全部保留，不覆盖、不删除。</p>
 *
 * <p>状态只能通过领域方法推进：同一版本只产生一次有效审批决定，
 * 各履约环节（采购登记、到货、领用）分别记录经办人与时间。</p>
 */
@Getter
@Entity
@Table(name = "purchase_order")
public class PurchaseOrder {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * 采购版本单号 PR-yyyyMMdd-NNN，每个版本可独立追踪。
     */
    @Column(nullable = false, length = 32)
    private String purchaseNo;

    /**
     * 采购组号 PG-NNNNNN，首申请自动生成，重提沿用。
     */
    @Column(nullable = false, length = 32)
    private String groupNo;

    /**
     * 申请版本，首版为 1，驳回重提递增。
     */
    @Column(nullable = false)
    private Integer version;

    /**
     * 上一已驳回版本，重提时必有。
     */
    @Column(length = 32)
    private String previousPurchaseNo;

    @Column(nullable = false, length = 32)
    private String repairNo;

    @Column(nullable = false)
    private Long factoryId;

    @Column(nullable = false)
    private Long workshopId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PurchaseOrderStatus status;

    @Column(nullable = false)
    private Long requesterId;

    /** 领用责任可随维修改派转移，申请人和申请快照仍为原值。 */
    private Long currentReceiverId;

    @Column(length = 200)
    private String requesterSnapshot;

    /**
     * 申请提交时间，同时作为采购列表的统计归属时间。
     */
    @Column(nullable = false)
    private LocalDateTime submittedAt;

    /**
     * 审批决定，同版本仅一条有效决定。
     */
    @Enumerated(EnumType.STRING)
    @Column(length = 16)
    private PurchaseApprovalResult approvalResult;

    @Column(length = 1000)
    private String approvalReason;

    private Long approvalBy;

    @Column(length = 200)
    private String approvalSnapshot;

    private LocalDateTime approvalAt;

    private Long procuringBy;

    @Column(length = 200)
    private String procuringSnapshot;

    private LocalDateTime procuringAt;

    @Column(length = 1000)
    private String procuringDescription;

    private Long arrivedBy;

    @Column(length = 200)
    private String arrivedSnapshot;

    private LocalDateTime arrivedAt;

    private Long receivedBy;

    @Column(length = 200)
    private String receivedSnapshot;

    private LocalDateTime receivedAt;

    /**
     * 业务版本乐观锁：每次成功状态动作递增，用于识别过期版本请求。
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

    protected PurchaseOrder() {
    }

    /**
     * 提交采购申请：生成采购号与版本，直接进入待审批。
     */
    public static PurchaseOrder submitted(String purchaseNo,
                                          String groupNo,
                                          Integer version,
                                          String previousPurchaseNo,
                                          String repairNo,
                                          Long factoryId,
                                          Long workshopId,
                                          Long requesterId,
                                          String requesterSnapshot,
                                          LocalDateTime submittedAt) {
        PurchaseOrder order = new PurchaseOrder();
        order.purchaseNo = purchaseNo;
        order.groupNo = groupNo;
        order.version = version;
        order.previousPurchaseNo = previousPurchaseNo;
        order.repairNo = repairNo;
        order.factoryId = factoryId;
        order.workshopId = workshopId;
        order.status = PurchaseOrderStatus.PENDING_APPROVAL;
        order.requesterId = requesterId;
        order.currentReceiverId = requesterId;
        order.requesterSnapshot = requesterSnapshot;
        order.submittedAt = submittedAt;
        order.createdBy = requesterId;
        order.createdTime = TimeUtil.now();
        order.updatedBy = requesterId;
        order.updatedTime = order.createdTime;
        return order;
    }

    /**
     * 固化审批决定。同一版本只产生一次有效决定，重复请求不改变首次决定。
     */
    public void approve(PurchaseApprovalResult result,
                        String reason,
                        Long operatorId,
                        String snapshot,
                        LocalDateTime approvedAt) {
        if (null != this.approvalResult) {
            return;
        }
        this.approvalResult = result;
        this.approvalReason = reason;
        this.approvalBy = operatorId;
        this.approvalSnapshot = snapshot;
        this.approvalAt = approvedAt;
        this.status = PurchaseApprovalResult.APPROVED == result
                ? PurchaseOrderStatus.APPROVED
                : PurchaseOrderStatus.REJECTED;
    }

    /**
     * 维修主管登记采购：记录采购开始、经办人与说明。
     */
    public void procure(Long operatorId, String snapshot, LocalDateTime procuringAt, String description) {
        this.status = PurchaseOrderStatus.PROCURING;
        this.procuringBy = operatorId;
        this.procuringSnapshot = snapshot;
        this.procuringAt = procuringAt;
        this.procuringDescription = description;
    }

    /**
     * 维修主管登记到货：到货凭证已固化，通知原维修员领用。
     */
    public void arrive(Long operatorId, String snapshot, LocalDateTime arrivedAt) {
        this.status = PurchaseOrderStatus.ARRIVED;
        this.arrivedBy = operatorId;
        this.arrivedSnapshot = snapshot;
        this.arrivedAt = arrivedAt;
    }

    /**
     * 原维修员本人确认领用：记录领用人与时间。
     */
    public void receive(Long operatorId, String snapshot, LocalDateTime receivedAt) {
        this.status = PurchaseOrderStatus.RECEIVED;
        this.receivedBy = operatorId;
        this.receivedSnapshot = snapshot;
        this.receivedAt = receivedAt;
    }

    /**
     * 是否为该采购组的最新版本。最新版本决定该组当前有效状态。
     */
    public boolean isLatestOf(Integer latestVersion) {
        return null != latestVersion && latestVersion.equals(this.version);
    }

    /** 交接未指定下一人时先暂停领用；重新派工后再恢复。 */
    public void transferReceiver(Long receiverId, Long operatorId, LocalDateTime time) {
        this.currentReceiverId = receiverId;
        touch(operatorId, time);
    }

    public void touch(Long operatorId, LocalDateTime time) {
        this.updatedBy = operatorId;
        this.updatedTime = time;
    }
}
