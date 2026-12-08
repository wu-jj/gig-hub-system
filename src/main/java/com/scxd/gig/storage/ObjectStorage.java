package com.scxd.gig.storage;

import java.io.InputStream;
import java.time.Duration;

/**
 * 对象存储抽象。
 * 业务侧只依赖本接口，不直接依赖 MinIO SDK，便于未启用对象存储时启动与测试。
 */
public interface ObjectStorage {

    /**
     * 写入对象。对象键由调用方按业务维度生成，同键重复写入视为覆盖，
     * 因此业务侧必须保证对象键带唯一附件号。
     *
     * @param objectKey   对象键
     * @param input       内容流
     * @param size        内容长度，未知时传 -1
     * @param contentType 内容类型
     * @return 实际写入结果
     */
    StoredObject put(String objectKey, InputStream input, long size, String contentType);

    /**
     * 读取对象内容。
     */
    InputStream read(String objectKey);

    /**
     * 生成限时下载链接，用于 App 直接下载原图。
     */
    String presignedDownloadUrl(String objectKey, Duration expiry);

    /**
     * 对象是否存在。
     */
    boolean exists(String objectKey);

    /**
     * 确保桶存在，不存在时创建。
     */
    void ensureBucket();
}
