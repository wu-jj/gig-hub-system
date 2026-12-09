package com.scxd.gig.app.data.model

import kotlinx.serialization.Serializable

/**
 * 附件与照片。
 * 原图与水印图分别给出对象键；水印未生成时 watermarkedKey 为空，客户端按原图展示。
 */
@Serializable
data class AttachmentDto(
    val attachmentNo: String? = null,
    val bizType: String? = null,
    val bizNo: String? = null,
    val roundNo: Int? = null,
    val dispatchNo: Int? = null,
    val purchaseVersion: Int? = null,
    val stage: String? = null,
    val machineCode: String? = null,
    val objectKey: String? = null,
    val watermarkedKey: String? = null,
    val contentType: String? = null,
    val fileSize: Long? = null,
    val shotAt: String? = null,
    val uploadedAt: String? = null,
    val uploaderId: Long? = null,
    val uploaderSnapshot: String? = null,
    val relatedOriginalNo: String? = null,
    val supplementReason: String? = null,
    val clientRecordId: String? = null,
    val syncStatus: String? = null,
    val operationNo: String? = null
) {
    val isImage: Boolean
        get() = contentType?.startsWith("image/", ignoreCase = true) == true
}
