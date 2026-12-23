package com.scxd.gig.attachment.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import javax.imageio.stream.MemoryCacheImageInputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteOrder;
import java.util.HexFormat;

import static org.assertj.core.api.Assertions.assertThat;

class PhotoOrientationTest {
    private static final String APP1 = "ffe10022457869660000";
    private static final String LITTLE = "49492a0008000000010012010300010000000600000000000000";
    private static final String BIG = "4d4d002a00000008000101120003000000010008000000000000";

    @Test
    void readsBothByteOrdersAndRestoresStream() throws IOException {
        // 跳过 APP0、非 EXIF 的 APP1 和填充字节，从非零位置开始读取。
        String prefix = "aabbffd8ffe000040102ffe100100000000000000000000000000000ff";
        for (String directory : new String[]{LITTLE, BIG}) {
            try (var input = stream(hex(prefix + APP1 + directory + "ffd9"))) {
                input.seek(2);
                input.setByteOrder(ByteOrder.LITTLE_ENDIAN);
                input.setBitOffset(3);
                assertThat(PhotoOrientation.read(input)).isEqualTo(directory.equals(LITTLE) ? 6 : 8);
                assertThat(input.getStreamPosition()).isEqualTo(2);
                assertThat(input.getBitOffset()).isEqualTo(3);
                assertThat(input.getByteOrder()).isEqualTo(ByteOrder.LITTLE_ENDIAN);
                assertThat(input.read()).isEqualTo(255);
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "89504e47", "ffd8ffd9", "ffd8ffe10001", "ffd8ffe10022ff",
            "ffd8ffda" + APP1 + BIG, "ffd8" + APP1 + "49492a00"})
    void ignoresMissingOrTruncatedData(String bytes) throws IOException {
        assertDefault(hex(bytes));
    }

    @Test
    void rejectsMalformedDirectory() throws IOException {
        // 字节序、魔数、越界偏移、超长目录、缺少方向、类型、值数量及方向值。
        for (int index : new int[]{0, 2, 4, 8, 10, 12, 14, 18}) {
            byte[] data = hex("ffd8" + APP1 + LITTLE);
            data[12 + index] = (byte) 0xff;
            assertDefault(data);
        }
    }

    @Test
    void limitsScanBeforeLateMetadata() throws IOException {
        var bytes = new ByteArrayOutputStream();
        bytes.writeBytes(hex("ffd8"));
        for (int i = 0; i < 9; i++) {
            bytes.writeBytes(hex("ffe0ffff"));
            bytes.writeBytes(new byte[65533]);
        }
        bytes.writeBytes(hex(APP1 + BIG));
        assertDefault(bytes.toByteArray());
    }

    @ParameterizedTest
    @CsvSource({"1,123456", "2,321654", "3,654321", "4,456123",
            "5,142536", "6,415263", "7,635241", "8,362514"})
    void transformsWithoutChangingSource(int orientation, String expected) {
        for (int type : new int[]{BufferedImage.TYPE_INT_RGB, BufferedImage.TYPE_INT_ARGB}) {
            BufferedImage source = new BufferedImage(3, 2, type);
            int mask = type == BufferedImage.TYPE_INT_RGB ? 0xff000000 : 0x73000000;
            int[] pixels = "123456".chars().map(c -> c | mask).toArray();
            source.setRGB(0, 0, 3, 2, pixels, 0, 3);
            BufferedImage result = PhotoOrientation.apply(source, orientation);
            int width = orientation < 5 ? 3 : 2;
            assertThat(result.getWidth()).isEqualTo(width);
            assertThat(result.getHeight()).isEqualTo(6 / width);
            assertThat(result.getRGB(0, 0, width, 6 / width, null, 0, width))
                    .containsExactly(expected.chars().map(c -> c | mask).toArray());
            assertThat(source.getRGB(0, 0, 3, 2, null, 0, 3)).containsExactly(pixels);
        }
    }

    private static void assertDefault(byte[] bytes) throws IOException {
        try (var input = stream(bytes)) {
            assertThat(PhotoOrientation.read(input)).isEqualTo(1);
            assertThat(input.getStreamPosition()).isZero();
        }
    }

    private static MemoryCacheImageInputStream stream(byte[] bytes) {
        return new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes));
    }

    private static byte[] hex(String text) {
        return HexFormat.of().parseHex(text);
    }
}
