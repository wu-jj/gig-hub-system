package com.scxd.gig.attachment.enums;

/**
 * 附件同步状态。
 * 服务端确认入库后固定为 CONFIRMED，只有 CONFIRMED 才计入业务有效凭证；
 * 其余取值用于描述客户端弱网暂存阶段，服务端不落库。
 */
public enum AttachmentSyncStatus {

    PENDING,
    TRANSFERRING,
    CONFIRMED,
    CONFLICT,
    FAILED
}
