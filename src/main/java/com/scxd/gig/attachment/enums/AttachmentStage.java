package com.scxd.gig.attachment.enums;

import com.scxd.gig.exception.ServiceException;

/**
 * 照片与附件阶段。
 * 阶段决定水印要求与是否属于补拍，提交后只允许追加，不允许覆盖或删除。
 */
public enum AttachmentStage {

    /**
     * 调试工位照，必须带时间与机台号水印
     */
    STATION(true, false),

    /**
     * 调试产品完工照，每轮送检必须本轮新照
     */
    PRODUCT(false, false),

    /**
     * 检验佐证照，每条不合格判定最多一张
     */
    EVIDENCE(false, false),

    /**
     * 调试现场准备不足反馈照
     */
    FEEDBACK(false, false),

    /**
     * 维修故障照
     */
    FAULT(false, false),

    /**
     * 维修到岗照，必须带时间与机台号水印
     */
    ARRIVAL(true, false),

    /**
     * 维修完工照
     */
    COMPLETION(false, false),

    /**
     * 主任现场确认照
     */
    CONFIRM(false, false),

    /**
     * 采购申请佐证
     */
    PURCHASE_EVIDENCE(false, false),

    /**
     * 采购到货凭证
     */
    ARRIVED(false, false),

    /**
     * 补拍，必须关联原照并填写补拍原因
     */
    SUPPLEMENT(false, true);

    private final boolean machineCodeRequired;

    private final boolean supplement;

    AttachmentStage(boolean machineCodeRequired, boolean supplement) {
        this.machineCodeRequired = machineCodeRequired;
        this.supplement = supplement;
    }

    /**
     * 该阶段是否必须携带机台水印内容。
     */
    public boolean isMachineCodeRequired() {
        return machineCodeRequired;
    }

    /**
     * 该阶段是否为补拍，补拍必须关联原照并填写原因。
     */
    public boolean isSupplement() {
        return supplement;
    }

    public static AttachmentStage of(String value) {
        if (value == null || value.isBlank()) {
            throw new ServiceException("照片阶段不能为空");
        }
        String normalized = value.trim();
        for (AttachmentStage stage : values()) {
            if (stage.name().equalsIgnoreCase(normalized)) {
                return stage;
            }
        }
        throw new ServiceException(String.format("未知的照片阶段【%s】", value));
    }
}
