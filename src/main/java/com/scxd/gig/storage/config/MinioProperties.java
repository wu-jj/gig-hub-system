package com.scxd.gig.storage.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * MinIO 对象存储配置。
 * 全部走环境变量注入，不在配置文件内写入明文密钥。
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "storage.minio")
public class MinioProperties {

    /**
     * 是否启用对象存储。未启用时附件相关接口明确报错，不做本地磁盘兜底。
     */
    private boolean enabled = false;

    /**
     * 服务地址，形如 http://127.0.0.1:9000
     */
    private String endpoint;

    /**
     * 桶名
     */
    private String bucket;

    /**
     * 访问密钥
     */
    private String accessKey;

    /**
     * 密钥
     */
    private String secretKey;

    /**
     * 区域，可为空
     */
    private String region;

    /**
     * 预签名下载链接有效期（秒），取值范围 1 ~ 604800
     */
    private int presignExpirySeconds = 900;
}
