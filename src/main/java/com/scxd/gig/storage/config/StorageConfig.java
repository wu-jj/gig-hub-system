package com.scxd.gig.storage.config;

import com.scxd.gig.exception.ServiceException;
import com.scxd.gig.storage.DisabledObjectStorage;
import com.scxd.gig.storage.MinioObjectStorage;
import com.scxd.gig.storage.ObjectStorage;
import io.minio.MinioClient;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;

/**
 * 对象存储装配。
 * 启用时创建 MinIO 客户端；未启用时装配占位实现，保证应用可启动、其余业务可用。
 */
@Configuration
@EnableConfigurationProperties(MinioProperties.class)
public class StorageConfig {

    @Bean
    @ConditionalOnProperty(prefix = "storage.minio", name = "enabled", havingValue = "true")
    public ObjectStorage minioObjectStorage(MinioProperties properties) {
        if (!StringUtils.hasText(properties.getEndpoint())
                || !StringUtils.hasText(properties.getBucket())
                || !StringUtils.hasText(properties.getAccessKey())
                || !StringUtils.hasText(properties.getSecretKey())) {
            throw new ServiceException("对象存储已启用，但 endpoint、bucket、access-key 或 secret-key 未配置完整");
        }
        MinioClient.Builder builder = MinioClient.builder()
                .endpoint(properties.getEndpoint())
                .credentials(properties.getAccessKey(), properties.getSecretKey());
        if (StringUtils.hasText(properties.getRegion())) {
            builder.region(properties.getRegion());
        }
        return new MinioObjectStorage(builder.build(), properties);
    }

    @Bean
    @ConditionalOnProperty(prefix = "storage.minio", name = "enabled", havingValue = "false", matchIfMissing = true)
    public ObjectStorage disabledObjectStorage() {
        return new DisabledObjectStorage();
    }
}
