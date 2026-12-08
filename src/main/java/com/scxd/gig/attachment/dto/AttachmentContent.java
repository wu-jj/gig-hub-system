package com.scxd.gig.attachment.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.io.InputStream;

/**
 * 附件内容流。
 *
 * @param stream      内容流，调用方负责关闭
 * @param contentType 内容类型
 * @param fileName    下载文件名
 * @param size        内容长度，未知时为 -1
 */
@Schema(description = "附件内容")
public record AttachmentContent(
        InputStream stream,
        String contentType,
        String fileName,
        long size
) {
}
