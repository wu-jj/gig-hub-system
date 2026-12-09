package com.scxd.gig.app.core.network

/**
 * 接口失败原因。
 *
 * code 与后端语义对齐：0 网络层失败，400 业务失败，401 未认证，403 无权限，409 状态或版本冲突。
 * 401/403 不能被业务成功码掩盖，界面必须按失败处理。
 */
class ApiException(
    val code: Int,
    override val message: String,
    cause: Throwable? = null
) : Exception(message, cause) {

    val isUnauthorized: Boolean get() = code == 401

    val isForbidden: Boolean get() = code == 403

    val isConflict: Boolean get() = code == 409

    val isNetwork: Boolean get() = code == 0

    /** 版本或状态冲突：界面应提示刷新单据后重试，而不是直接判失败。 */
    val needsRefresh: Boolean get() = code == 409
}
