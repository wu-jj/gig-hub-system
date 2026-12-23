package com.scxd.gig.attachment.service;

import com.scxd.gig.exception.ServiceException;

import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Iterator;
import java.util.Locale;
import java.util.Set;

/**
 * 现场照片等比预览。先读取尺寸和方向，解码时直接降采样，
 * 避免为一张小卡片展开整张手机原图。编码结果不携带原始定位等元数据。
 */
final class PhotoPreview {

    private static final Set<String> FORMATS = Set.of("JPEG", "PNG", "GIF", "BMP");
    private static final long MAX_PIXELS = 64_000_000L;
    private static final int MAX_EDGE = 16_384;

    private PhotoPreview() {
    }

    /** 根据文件内容识别格式，无法预览时由前端提供原图入口，不自动传输原文件。 */
    static byte[] encode(InputStream source, int edge) throws IOException {
        try (var input = new MemoryCacheImageInputStream(source)) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                throw new ServiceException("此照片格式无法预览，请查看原图");
            }
            ImageReader reader = readers.next();
            try {
                String format = reader.getFormatName().toUpperCase(Locale.ROOT);
                if (!FORMATS.contains(format)) {
                    throw new ServiceException("此照片格式无法预览，请查看原图");
                }
                int orientation = "JPEG".equals(format) ? PhotoOrientation.read(input) : 1;
                reader.setInput(input, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                int longest = Math.max(width, height);
                if (width <= 0 || height <= 0 || longest > MAX_EDGE || (long) width * height > MAX_PIXELS) {
                    throw new ServiceException("照片尺寸超出预览范围，请查看原图");
                }
                ImageReadParam options = reader.getDefaultReadParam();
                int sample = Math.max(1, longest / edge);
                options.setSourceSubsampling(sample, sample, 0, 0);
                double scale = Math.min(1.0, (double) edge / longest);
                int targetWidth = Math.max(1, (int) Math.round(width * scale));
                int targetHeight = Math.max(1, (int) Math.round(height * scale));
                BufferedImage small = resize(reader.read(0, options), targetWidth, targetHeight);
                return jpeg(PhotoOrientation.apply(small, orientation));
            } finally {
                reader.dispose();
            }
        }
    }

    /** 不放大小图，透明区域铺白底，便于查看透明背景的检具图和截图。 */
    private static BufferedImage resize(BufferedImage source, int width, int height) {
        var result = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D canvas = result.createGraphics();
        try {
            canvas.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            canvas.drawImage(source, 0, 0, width, height, Color.WHITE, null);
        } finally {
            canvas.dispose();
        }
        return result;
    }

    private static byte[] jpeg(BufferedImage image) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var output = new MemoryCacheImageOutputStream(bytes)) {
            if (!ImageIO.write(image, "jpeg", output)) {
                throw new IOException("当前环境不支持 JPEG 编码");
            }
        }
        return bytes.toByteArray();
    }
}
