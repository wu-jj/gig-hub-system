package com.scxd.gig.app.core.util

import java.util.UUID

/**
 * 客户端标识生成。
 *
 * requestId 用于写动作幂等：同一意图重试必须保持不变，所以调用方要自己保存并复用，
 * 不能每次点按钮都重新生成（否则重复提交会产生两条记录）。
 * clientRecordId 用于弱网暂存：本地记录号稳定，重传时后端据此识别同一张照片。
 */
object Ids {

    /** 后端限制 64 字符以内，这里固定 36 字符。 */
    fun requestId(): String = "APP-" + UUID.randomUUID().toString().replace("-", "").take(32)

    /** 本地照片记录号，重传保持不变。 */
    fun clientRecordId(): String = "PH-" + UUID.randomUUID().toString().replace("-", "").take(30)
}
