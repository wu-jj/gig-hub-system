package com.scxd.gig.storage;

import com.scxd.gig.application.config.GlobalControllerAdvice;
import com.scxd.gig.exception.ServiceException;
import com.scxd.gig.exception.StorageWriteException;
import com.scxd.gig.storage.config.MinioProperties;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.io.ByteArrayInputStream;
import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class MinioObjectStorageTest {

    @Test
    @DisplayName("写入失败时返回可补传的 503，隐藏底层异常并保留普通业务校验码")
    void storageWriteFailureIsRetryable() throws Exception {
        MinioClient client = mock(MinioClient.class);
        when(client.putObject(any(PutObjectArgs.class))).thenThrow(new IOException("存储连接中断"));
        MinioProperties properties = new MinioProperties();
        properties.setBucket("test-attachments");
        MinioObjectStorage storage = new MinioObjectStorage(client, properties);
        var failure = assertThrows(StorageWriteException.class, () ->
                storage.put("photo.jpg", new ByteArrayInputStream(new byte[]{1}), 1, "image/jpeg"));

        var advice = new GlobalControllerAdvice();
        var response = advice.handle(failure);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(response.getBody().code()).isEqualTo(503);
        assertThat(response.getBody().message()).isEqualTo("附件上传失败，请稍后重试");
        assertThat(advice.handle(new ServiceException("照片阶段错误")).code()).isEqualTo(400);
    }
}
