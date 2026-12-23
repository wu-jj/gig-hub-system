package com.scxd.gig.attachment.service;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import com.google.common.io.ByteStreams;
import com.google.common.util.concurrent.UncheckedExecutionException;
import com.scxd.gig.attachment.dto.AttachmentContent;
import com.scxd.gig.exception.ServiceException;
import com.scxd.gig.storage.ObjectStorage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

/**
 * 工单照片预览。历史照片和新照片按需生成，预览只存在服务内存中，
 * 不写回附件桶，不产生业务凭证，也不替换原图。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AttachmentPreviewService {

    private static final int THUMB_EDGE = 384;
    private static final int LARGE_EDGE = 1440;
    private static final long MAX_SOURCE_BYTES = 20L * 1024 * 1024;

    private final AttachmentService attachmentService;
    private final ObjectStorage objectStorage;

    /** 照片不可覆盖。补拍或生成水印后对象键不同，两档预览也分别缓存。 */
    private record PreviewKey(String objectKey, int edge) {
    }

    // 同一张同一尺寸的首次请求共用一次计算，只缓存成功编码的 JPEG，按实际字节数淘汰。
    private final Cache<PreviewKey, byte[]> previews = CacheBuilder.newBuilder()
            .maximumWeight(24L * 1024 * 1024)
            .weigher((PreviewKey key, byte[] value) -> value.length)
            .expireAfterAccess(Duration.ofMinutes(20))
            .build();

    /** 单机部署限制解码并发，避免多人打开不同工单时挤占正常业务资源。 */
    private final Semaphore generators = new Semaphore(2, true);

    /**
     * 每次都先核对当前账号和单据范围。缓存仅复用图片内容，绝不复用授权结果。
     */
    public AttachmentContent preview(String attachmentNo, boolean large) {
        String objectKey = attachmentService.readableObjectKey(attachmentNo);
        PreviewKey key = new PreviewKey(objectKey, large ? LARGE_EDGE : THUMB_EDGE);
        try {
            byte[] bytes = previews.get(key, () -> generate(key));
            return new AttachmentContent(new ByteArrayInputStream(bytes), MediaType.IMAGE_JPEG_VALUE,
                    "preview-" + key.edge() + ".jpg", bytes.length);
        } catch (ExecutionException | UncheckedExecutionException e) {
            if (e.getCause() instanceof ServiceException failure) {
                throw failure;
            }
            log.warn("生成照片预览失败，附件编号={}，长边={}，原因={}",
                    attachmentNo, key.edge(), e.getCause().getClass().getSimpleName());
            throw new ServiceException("无法生成预览，请查看原图或下载附件");
        }
    }

    private byte[] generate(PreviewKey key) throws IOException {
        try {
            if (!generators.tryAcquire(3, TimeUnit.SECONDS)) {
                throw new ServiceException("照片预览繁忙，请稍后重试");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ServiceException("照片预览已中断，请稍后重试");
        }
        try (InputStream original = objectStorage.read(key.objectKey())) {
            return PhotoPreview.encode(ByteStreams.limit(original, MAX_SOURCE_BYTES), key.edge());
        } finally {
            generators.release();
        }
    }
}
