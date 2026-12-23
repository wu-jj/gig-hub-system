package com.scxd.gig.attachment.service;

import javax.imageio.stream.ImageInputStream;
import java.awt.image.BufferedImage;
import java.io.EOFException;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** 只读取 JPEG 主图的 EXIF 方向，只变换已缩小的预览。 */
final class PhotoOrientation {
    private static final int SCAN_LIMIT = 512 * 1024;

    private PhotoOrientation() {}

    static int read(ImageInputStream stream) throws IOException {
        long start = stream.getStreamPosition();
        int bit = stream.getBitOffset();
        ByteOrder order = stream.getByteOrder();
        try {
            stream.setByteOrder(ByteOrder.BIG_ENDIAN);
            if (stream.readUnsignedShort() != 0xffd8) return 1;
            long end = start + SCAN_LIMIT;
            while (stream.getStreamPosition() + 2 <= end && stream.read() == 0xff) {
                int marker;
                do {
                    if (stream.getStreamPosition() >= end) return 1;
                    marker = stream.read();
                } while (marker == 0xff);
                // 扫描数据开始后不再查找标记，避免把压缩像素误作元数据。
                if (marker <= 0 || marker == 0xda || marker == 0xd9 || marker == 0xd8) return 1;
                if (marker == 1 || (marker >= 0xd0 && marker <= 0xd7)) continue;
                if (stream.getStreamPosition() + 2 > end) return 1;
                int size = stream.readUnsignedShort() - 2;
                if (size < 0 || stream.getStreamPosition() + size > end) return 1;
                if (marker == 0xe1 && size >= 14) {
                    byte[] segment = new byte[size];
                    stream.readFully(segment);
                    ByteBuffer data = ByteBuffer.wrap(segment);
                    if (data.getInt() == 0x45786966 && data.getShort() == 0) {
                        return orientation(data.slice());
                    }
                } else {
                    stream.seek(stream.getStreamPosition() + size);
                }
            }
            return 1;
        } catch (EOFException truncated) {
            return 1;
        } finally {
            stream.setByteOrder(order);
            stream.seek(start);
            stream.setBitOffset(bit);
        }
    }

    /** TIFF 偏移相对字节序标识。只采信首个目录内单值 SHORT，不跟随缩略图指针。 */
    private static int orientation(ByteBuffer tiff) {
        int signature = tiff.getShort();
        if (signature == 0x4949) tiff.order(ByteOrder.LITTLE_ENDIAN);
        else if (signature != 0x4d4d) return 1;
        if (tiff.getShort() != 42) return 1;
        int offset = tiff.getInt();
        if (offset < 8 || offset > tiff.limit() - 2) return 1;
        int count = Short.toUnsignedInt(tiff.getShort(offset));
        int entry = offset + 2;
        if (count * 12 > tiff.limit() - entry) return 1;
        for (int i = 0; i < count; i++, entry += 12) {
            if (tiff.getShort(entry) != 0x0112) continue;
            if (tiff.getShort(entry + 2) != 3 || tiff.getInt(entry + 4) != 1) return 1;
            int value = tiff.getShort(entry + 8);
            return value >= 1 && value <= 8 ? value : 1;
        }
        return 1;
    }

    static BufferedImage apply(BufferedImage source, int orientation) {
        if (orientation < 2 || orientation > 8) return source;
        int w = source.getWidth(), h = source.getHeight();
        // 5 至 8 先按源坐标翻转，再交换横纵轴，避免插值改变水印像素。
        boolean swap = orientation >= 5;
        boolean flipX = orientation == 2 || orientation == 3 || orientation == 7 || orientation == 8;
        boolean flipY = orientation == 3 || orientation == 4 || orientation == 6 || orientation == 7;
        BufferedImage result = new BufferedImage(swap ? h : w, swap ? w : h,
                source.getColorModel().hasAlpha() ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < h; y++) {
            int dy = flipY ? h - 1 - y : y;
            for (int x = 0; x < w; x++) {
                int dx = flipX ? w - 1 - x : x;
                result.setRGB(swap ? dy : dx, swap ? dx : dy, source.getRGB(x, y));
            }
        }
        return result;
    }
}
