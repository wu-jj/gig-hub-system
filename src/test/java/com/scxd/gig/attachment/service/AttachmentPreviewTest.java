package com.scxd.gig.attachment.service;

import com.scxd.gig.application.config.GlobalControllerAdvice;
import com.scxd.gig.attachment.access.AttachmentAccessService;
import com.scxd.gig.attachment.controller.AttachmentController;
import com.scxd.gig.attachment.dto.AttachmentContent;
import com.scxd.gig.attachment.entity.Attachment;
import com.scxd.gig.attachment.enums.AttachmentBizType;
import com.scxd.gig.attachment.repository.AttachmentRepository;
import com.scxd.gig.exception.ForbiddenException;
import com.scxd.gig.exception.ServiceException;
import com.scxd.gig.security.authorization.CurrentOperatorService;
import com.scxd.gig.security.authorization.OperatorContext;
import com.scxd.gig.storage.ObjectStorage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Optional;
import java.util.Random;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 预览不能改变原凭证，也不能让缓存绕过工单的读取范围。 */
class AttachmentPreviewTest {

    private final AttachmentRepository repository = mock(AttachmentRepository.class);
    private final CurrentOperatorService users = mock(CurrentOperatorService.class);
    private final AttachmentAccessService access = mock(AttachmentAccessService.class);
    private final ObjectStorage storage = mock(ObjectStorage.class);
    private final OperatorContext operator = mock(OperatorContext.class);
    private final Attachment entry = mock(Attachment.class);
    private final AttachmentService attachments = new AttachmentService(repository, storage, null, users, access, null, null);
    private final AttachmentPreviewService previews = new AttachmentPreviewService(attachments, storage);
    private final AttachmentController controller = new AttachmentController(attachments, previews);

    @BeforeEach
    void prepare() {
        when(users.current()).thenReturn(operator);
        when(repository.findByAttachmentNo("AT-1")).thenReturn(Optional.of(entry));
        when(entry.getBizType()).thenReturn(AttachmentBizType.DEBUG);
        when(entry.getBizNo()).thenReturn("WO-1");
        when(entry.getObjectKey()).thenReturn("debug/1.jpg");
        when(entry.getContentType()).thenReturn("image/jpeg");
    }

    @Test
    void 网页两档参数与旧版无参数读取兼容且收权后返回禁止访问() throws Exception {
        var mvc = MockMvcBuilders.standaloneSetup(controller).setControllerAdvice(new GlobalControllerAdvice()).build();
        String path = "/attachment/AT-1/content";
        byte[] original = photo(1800, 1200, 1);
        when(storage.read("debug/1.jpg")).thenAnswer(call -> new ByteArrayInputStream(original));
        when(entry.getFileSize()).thenReturn((long) original.length);
        var thumb = mvc.perform(get(path).param("preview", "true"))
                .andExpect(status().isOk()).andExpect(content().contentType(MediaType.IMAGE_JPEG))
                .andReturn().getResponse();
        assertSize(thumb.getContentAsByteArray(), 384, 256);
        var large = mvc.perform(get(path).param("preview", "true").param("large", "true"))
                .andExpect(status().isOk()).andReturn().getResponse();
        assertSize(large.getContentAsByteArray(), 1440, 960);
        mvc.perform(get(path)).andExpect(status().isOk()).andExpect(content().bytes(original));
        doThrow(new ForbiddenException("无权查看")).when(access)
                .requireReadable(operator, AttachmentBizType.DEBUG, "WO-1");
        mvc.perform(get(path).param("preview", "true")).andExpect(status().isForbidden());
        mvc.perform(get(path)).andExpect(status().isForbidden());
        verify(storage, times(3)).read("debug/1.jpg");
    }

    @Test
    void 两档预览按长边等比缩小且普通下载保留原始字节() throws IOException {
        byte[] original = photo(2400, 1800, 5);
        when(storage.read("debug/1.jpg")).thenAnswer(call -> new ByteArrayInputStream(original));
        when(entry.getFileSize()).thenReturn((long) original.length);
        var thumb = controller.content("AT-1", true, false);
        byte[] bytes = thumb.getBody().getContentAsByteArray();
        assertThat(thumb.getHeaders().getContentLength()).isEqualTo(bytes.length);
        assertThat(thumb.getHeaders().getContentType()).isEqualTo(MediaType.IMAGE_JPEG);
        assertThat(thumb.getHeaders().getCacheControl()).contains("no-store");
        assertThat(thumb.getHeaders().getFirst("Server-Timing")).startsWith("prepare;dur=");
        assertSize(bytes, 384, 288);
        assertSize(controller.content("AT-1", true, true).getBody().getContentAsByteArray(), 1440, 1080);
        assertThat(controller.content("AT-1", false, false).getBody().getContentAsByteArray()).isEqualTo(original);
        verify(storage, times(3)).read("debug/1.jpg");
        verifyNoMoreInteractions(storage);
    }

    @Test
    void 命中缓存仍重新鉴权且优先使用新水印() throws IOException {
        byte[] first = photo(30, 60, 1);
        byte[] second = photo(40, 80, 2);
        when(storage.read("debug/1.jpg")).thenReturn(new ByteArrayInputStream(first));
        when(storage.read("marked/1.jpg")).thenReturn(new ByteArrayInputStream(second));
        assertSize(readThumb(), 30, 60);
        assertSize(readThumb(), 30, 60);
        verify(storage).read("debug/1.jpg");
        when(entry.getWatermarkedKey()).thenReturn("marked/1.jpg");
        assertSize(readThumb(), 40, 80);
        doThrow(new ForbiddenException("无权查看")).when(access)
                .requireReadable(operator, AttachmentBizType.DEBUG, "WO-1");
        assertThrows(ForbiddenException.class, this::readThumb);
        verify(access, times(4)).requireReadable(operator, AttachmentBizType.DEBUG, "WO-1");
        verify(storage).read("marked/1.jpg");
    }

    @Test
    void 无法解码时不回退原图不缓存失败且关闭对象流() throws IOException {
        var bad = spy(new ByteArrayInputStream(new byte[]{1, 2}));
        var good = spy(new ByteArrayInputStream(photo(64, 48, 1)));
        when(storage.read("debug/1.jpg")).thenReturn(bad, good);
        assertThrows(ServiceException.class, this::readThumb);
        verify(bad).close();
        assertSize(readThumb(), 64, 48);
        verify(good).close();
    }

    @Test
    void 同一凭证并发预览只读取一次原图且每个请求单独鉴权() throws Exception {
        int count = 8;
        byte[] original = photo(1200, 900, 3);
        var start = new CountDownLatch(1);
        var ready = new CountDownLatch(count);
        when(storage.read("debug/1.jpg")).thenAnswer(call -> new ByteArrayInputStream(original));
        var pool = Executors.newFixedThreadPool(count);
        try {
            var results = new ArrayList<Future<byte[]>>();
            for (int i = 0; i < count; i++) {
                results.add(pool.submit(() -> {
                    ready.countDown();
                    start.await();
                    return readThumb();
                }));
            }
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            byte[] first = results.get(0).get(10, TimeUnit.SECONDS);
            assertSize(first, 384, 288);
            for (Future<byte[]> result : results) {
                assertThat(result.get(10, TimeUnit.SECONDS)).isEqualTo(first);
            }
            verify(storage).read("debug/1.jpg");
            verify(access, times(count)).requireReadable(operator, AttachmentBizType.DEBUG, "WO-1");
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void 透明图片铺白且超宽照片不参与预览() throws IOException {
        var transparent = new BufferedImage(50, 30, BufferedImage.TYPE_INT_ARGB);
        byte[] png = encode(transparent, "png");
        var thumb = ImageIO.read(new ByteArrayInputStream(PhotoPreview.encode(new ByteArrayInputStream(png), 384)));
        assertThat(thumb.getRGB(5, 5)).isEqualTo(0xffffffff);
        byte[] wide = encode(new BufferedImage(17000, 1, BufferedImage.TYPE_INT_RGB), "png");
        assertThrows(ServiceException.class, () -> PhotoPreview.encode(new ByteArrayInputStream(wide), 384));
    }

    /** 用接近现场传输体积的三张合成照片对比流量。只记录本地耗时，不把机器性能作为断言。 */
    @Test
    void 详情首屏传输量与第二次查看复用() throws IOException {
        long originalBytes = 0;
        long thumbBytes = 0;
        long coldTime = 0;
        long warmTime = 0;
        for (int i = 0; i < 3; i++) {
            String key = "debug/test-" + i + ".jpg";
            byte[] original = photo(2600, 2000 + 150 * i, i);
            when(entry.getObjectKey()).thenReturn(key);
            when(storage.read(key)).thenAnswer(call -> new ByteArrayInputStream(original));
            long start = System.nanoTime();
            byte[] first = readThumb();
            long warm = System.nanoTime();
            byte[] second = readThumb();
            warmTime += System.nanoTime() - warm;
            coldTime += warm - start;
            assertThat(second).isEqualTo(first);
            verify(storage).read(key);
            originalBytes += original.length;
            thumbBytes += first.length;
        }
        assertThat(thumbBytes).isLessThan(originalBytes / 10);
        System.out.printf("三张合成 JPEG：原图 %d 字节，缩略图 %d 字节，本地首次预览 %.1f 毫秒，缓存复用 %.1f 毫秒%n",
                originalBytes, thumbBytes, coldTime / 1_000_000.0, warmTime / 1_000_000.0);
    }

    private byte[] readThumb() throws IOException {
        AttachmentContent content = previews.preview("AT-1", false);
        try (var stream = content.stream()) {
            return stream.readAllBytes();
        }
    }

    private static byte[] photo(int width, int height, int seed) throws IOException {
        var image = new BufferedImage(width, height, BufferedImage.TYPE_3BYTE_BGR);
        new Random(seed).nextBytes(((DataBufferByte) image.getRaster().getDataBuffer()).getData());
        return encode(image, "jpeg");
    }

    private static byte[] encode(BufferedImage image, String format) throws IOException {
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(image, format, bytes);
        return bytes.toByteArray();
    }

    private static void assertSize(byte[] bytes, int width, int height) throws IOException {
        BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(bytes));
        assertThat(decoded.getWidth()).isEqualTo(width);
        assertThat(decoded.getHeight()).isEqualTo(height);
    }
}
