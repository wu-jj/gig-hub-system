package com.scxd.gig.app.data.model

import kotlinx.serialization.Serializable

/**
 * 登录成功后返回的账号信息。
 * roles 是中文角色名列表，permissionCodes 是权限 ID 列表；真正的权限判定仍在服务端每次请求时重新校验。
 */
@Serializable
data class UserVo(
    val userId: Long? = null,
    val username: String? = null,
    val email: String? = null,
    val employeeNo: String? = null,
    val displayName: String? = null,
    val factoryId: Long? = null,
    val workshopId: Long? = null,
    val clientScope: String? = null,
    val roles: List<String> = emptyList(),
    val permissionCodes: List<Long> = emptyList(),
    val sessionTimeoutSeconds: Int? = null,
    /** 本人组织名称只用于展示，旧版登录缓存或未绑定组织时为空。 */
    val factoryName: String? = null,
    val workshopName: String? = null
) {
    fun hasPermission(code: Long): Boolean = permissionCodes.contains(code)

    fun hasRole(role: String): Boolean = roles.any { it == role }

    val displayLabel: String
        get() = displayName?.takeIf { it.isNotBlank() }
            ?: employeeNo?.takeIf { it.isNotBlank() }
            ?: username.orEmpty()
}

/** /user/me 的响应，只含基础资料，不含权限；权限以登录返回的 UserVo 为准。 */
@Serializable
data class UserResponseDto(
    val id: Long? = null,
    val username: String? = null,
    val email: String? = null,
    val nickname: String? = null,
    val avatar: String? = null
)

/** 派单与派工候选人，只暴露必要字段。 */
@Serializable
data class UserAccountDto(
    val id: Long? = null,
    val username: String? = null,
    val employeeNo: String? = null,
    val displayName: String? = null,
    val factoryId: Long? = null,
    val workshopId: Long? = null,
    val clientScope: String? = null,
    val enabled: Boolean? = null,
    val roles: List<String> = emptyList()
) {
    val displayLabel: String
        get() = displayName?.takeIf { it.isNotBlank() }
            ?: employeeNo?.takeIf { it.isNotBlank() }
            ?: username.orEmpty()
}
