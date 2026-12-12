package com.scxd.gig.app.data.model

import kotlinx.serialization.Serializable

/** 工作台从组织资料接口读取当前账号绑定的工厂、车间名称。 */
@Serializable
data class OrganizationNameDto(val id: Long, val name: String)

/** 机台台账。code 是照片水印内容。 */
@Serializable
data class MachineDto(
    val id: Long? = null,
    val factoryId: Long? = null,
    val workshopId: Long? = null,
    val lineId: Long? = null,
    val code: String? = null,
    val name: String? = null,
    val status: String? = null
) {
    val displayLabel: String get() = listOfNotNull(code?.takeIf { it.isNotBlank() }, name?.takeIf { it.isNotBlank() })
        .joinToString(" ")
        .ifBlank { "机台 $id" }
}

/** 检具台账。 */
@Serializable
data class FixtureAssetDto(
    val id: Long? = null,
    val factoryId: Long? = null,
    val workshopId: Long? = null,
    val code: String? = null,
    val name: String? = null,
    val station: String? = null,
    val status: String? = null
) {
    val displayLabel: String get() = listOfNotNull(code?.takeIf { it.isNotBlank() }, name?.takeIf { it.isNotBlank() })
        .joinToString(" ")
        .ifBlank { "检具 $id" }
}

/** 调试产品。processIds 是该产品可用工序。 */
@Serializable
data class ProductDto(
    val id: Long? = null,
    val code: String? = null,
    val model: String? = null,
    val status: String? = null,
    val processIds: List<Long> = emptyList()
) {
    val displayLabel: String get() = listOfNotNull(model?.takeIf { it.isNotBlank() }, code?.takeIf { it.isNotBlank() })
        .joinToString(" / ")
        .ifBlank { "产品 $id" }
}

/** 工序。 */
@Serializable
data class ProcessDto(
    val id: Long? = null,
    val code: String? = null,
    val name: String? = null,
    val status: String? = null
) {
    val displayLabel: String get() = listOfNotNull(name?.takeIf { it.isNotBlank() }, code?.takeIf { it.isNotBlank() })
        .joinToString(" / ")
        .ifBlank { "工序 $id" }
}

/** 故障分类。 */
@Serializable
data class FaultTypeDto(
    val id: Long? = null,
    val code: String? = null,
    val name: String? = null,
    val status: String? = null
) {
    val displayLabel: String get() = name?.takeIf { it.isNotBlank() } ?: code.orEmpty()
}
