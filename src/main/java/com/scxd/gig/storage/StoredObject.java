package com.scxd.gig.storage;

/**
 * 对象写入结果。
 *
 * @param bucket      桶名
 * @param objectKey   对象键
 * @param size        内容长度
 * @param contentType 内容类型
 */
public record StoredObject(
        String bucket,
        String objectKey,
        long size,
        String contentType
) {
}
