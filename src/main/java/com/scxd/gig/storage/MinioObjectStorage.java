package com.scxd.gig.storage;

import com.scxd.gig.exception.ServiceException;
import com.scxd.gig.exception.StorageWriteException;
import com.scxd.gig.storage.config.MinioProperties;
import io.minio.BucketExistsArgs;
import io.minio.GetObjectArgs;
import io.minio.GetPresignedObjectUrlArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.StatObjectArgs;
import io.minio.StatObjectResponse;
import io.minio.http.Method;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.util.StringUtils;

import java.io.InputStream;
import java.time.Duration;
import java.util.concurrent.TimeUnit;

/**
 * MinIO 对象存储实现。
 * 异常统一转换为业务异常，避免把 SDK 的受检异常泄漏到业务层。
 */
@Slf4j
@RequiredArgsConstructor
public class MinioObjectStorage implements ObjectStorage {

    private final MinioClient minioClient;

    private final MinioProperties properties;

    @Override
    public StoredObject put(String objectKey, InputStream input, long size, String contentType) {
        requireBucket();
        try {
            minioClient.putObject(PutObjectArgs.builder()
                    .bucket(properties.getBucket())
                    .object(objectKey)
                    .stream(input, size, -1)
                    .contentType(contentType)
                    .build());
            return new StoredObject(properties.getBucket(), objectKey, size, contentType);
        } catch (Exception e) {
            log.error("对象存储写入失败，objectKey={}", objectKey, e);
            throw new StorageWriteException();
        }
    }

    @Override
    public InputStream read(String objectKey) {
        requireBucket();
        try {
            return minioClient.getObject(GetObjectArgs.builder()
                    .bucket(properties.getBucket())
                    .object(objectKey)
                    .build());
        } catch (Exception e) {
            log.error("对象存储读取失败，objectKey={}", objectKey, e);
            throw new ServiceException("附件读取失败，请稍后重试");
        }
    }

    @Override
    public String presignedDownloadUrl(String objectKey, Duration expiry) {
        requireBucket();
        long seconds = expiry == null ? properties.getPresignExpirySeconds() : expiry.getSeconds();
        if (seconds < 1 || seconds > 604800) {
            throw new ServiceException("下载链接有效期必须在 1 秒到 7 天之间");
        }
        try {
            return minioClient.getPresignedObjectUrl(GetPresignedObjectUrlArgs.builder()
                    .method(Method.GET)
                    .bucket(properties.getBucket())
                    .object(objectKey)
                    .expiry((int) seconds, TimeUnit.SECONDS)
                    .build());
        } catch (Exception e) {
            log.error("生成下载链接失败，objectKey={}", objectKey, e);
            throw new ServiceException("下载链接生成失败，请稍后重试");
        }
    }

    @Override
    public boolean exists(String objectKey) {
        requireBucket();
        try {
            StatObjectResponse stat = minioClient.statObject(StatObjectArgs.builder()
                    .bucket(properties.getBucket())
                    .object(objectKey)
                    .build());
            return stat != null;
        } catch (Exception e) {
            log.debug("对象不存在或无法访问，objectKey={}", objectKey);
            return false;
        }
    }

    @Override
    public void ensureBucket() {
        requireBucket();
        try {
            boolean exists = minioClient.bucketExists(BucketExistsArgs.builder()
                    .bucket(properties.getBucket())
                    .build());
            if (!exists) {
                minioClient.makeBucket(MakeBucketArgs.builder()
                        .bucket(properties.getBucket())
                        .build());
                log.info("已创建对象存储桶 {}", properties.getBucket());
            }
        } catch (Exception e) {
            log.error("对象存储桶检查失败，bucket={}", properties.getBucket(), e);
            throw new ServiceException("对象存储不可用，请联系管理员");
        }
    }

    private void requireBucket() {
        if (!StringUtils.hasText(properties.getBucket())) {
            throw new ServiceException("对象存储桶未配置，请联系管理员");
        }
    }
}
