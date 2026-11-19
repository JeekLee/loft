package com.jeeklee.loft.studio.application.service;

import static org.assertj.core.api.Assertions.*;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class DoorPhotoValidatorTest {
    private final DoorPhotoValidator validator = new DoorPhotoValidator();

    static byte[] png(int size, int argb) throws Exception {
        var image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < size; y++) for (int x = 0; x < size; x++) image.setRGB(x, y, argb);
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(image, "png", bytes);
        return bytes.toByteArray();
    }

    @Test
    void rejectsIndexedPngs() throws Exception {
        byte[] red = {(byte) 0x6e}, green = {(byte) 0x96}, blue = {(byte) 0xe6};
        var indexed = new BufferedImage(
                96, 96, BufferedImage.TYPE_BYTE_INDEXED, new java.awt.image.IndexColorModel(8, 1, red, green, blue));
        var writer = ImageIO.getImageWritersByFormatName("png").next();
        var bytes = new ByteArrayOutputStream();
        try (var output = ImageIO.createImageOutputStream(bytes)) {
            writer.setOutput(output);
            var parameters = writer.getDefaultWriteParam();
            parameters.setProgressiveMode(javax.imageio.ImageWriteParam.MODE_DEFAULT);
            writer.write(null, new javax.imageio.IIOImage(indexed, null, null), parameters);
        } finally {
            writer.dispose();
        }
        assertThatThrownBy(() -> validator.validate(bytes.toByteArray())).hasMessageContaining("PNG");
    }

    @Test
    void acceptsRgbAdam7Pngs() throws Exception {
        var image = new BufferedImage(96, 96, BufferedImage.TYPE_INT_RGB);
        image.setRGB(0, 0, 0x123456);
        var writer = ImageIO.getImageWritersByFormatName("png").next();
        var bytes = new ByteArrayOutputStream();
        try (var output = ImageIO.createImageOutputStream(bytes)) {
            writer.setOutput(output);
            var parameters = writer.getDefaultWriteParam();
            parameters.setProgressiveMode(javax.imageio.ImageWriteParam.MODE_DEFAULT);
            writer.write(null, new javax.imageio.IIOImage(image, null, null), parameters);
        } finally {
            writer.dispose();
        }
        byte[] clean = validator.validate(bytes.toByteArray());
        assertThat(ImageIO.read(new java.io.ByteArrayInputStream(clean)).getRGB(0, 0) & 0xffffff)
                .isEqualTo(0x123456);
    }

    @Test
    void acceptsAndReencodesFullColourImage() throws Exception {
        byte[] clean = validator.validate(png(96, 0xff6e96e6));
        assertThat(ImageIO.read(new java.io.ByteArrayInputStream(clean)).getWidth())
                .isEqualTo(96);
    }

    @Test
    void stripsAncillaryChunksAndRefusesTruncatedAndLyingHeaders() throws Exception {
        byte[] original = png(96, 0xff6e96e6);
        byte[] text = "tEXtprivate-note\0must-disappear".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        var crc = new java.util.zip.CRC32();
        crc.update(text);
        var chunk = new ByteArrayOutputStream();
        chunk.write(ByteBuffer.allocate(4).putInt(text.length - 4).array());
        chunk.write(text);
        chunk.write(ByteBuffer.allocate(4).putInt((int) crc.getValue()).array());
        var withText = new ByteArrayOutputStream();
        withText.write(original, 0, 33);
        withText.write(chunk.toByteArray());
        withText.write(original, 33, original.length - 33);
        byte[] clean = validator.validate(withText.toByteArray());
        assertThat(new String(clean, java.nio.charset.StandardCharsets.ISO_8859_1))
                .doesNotContain("private-note", "tEXt");
        assertThatThrownBy(() -> validator.validate(java.util.Arrays.copyOf(original, 40)))
                .hasMessageContaining("PNG");
        byte[] lie = png(97, 0xff6e96e6);
        ByteBuffer.wrap(lie).putInt(16, 96).putInt(20, 96);
        // Repair CRC so only the mismatch between IHDR and the compressed scanlines reveals the lie.
        var headerCrc = new java.util.zip.CRC32();
        headerCrc.update(lie, 12, 17);
        ByteBuffer.wrap(lie).putInt(29, (int) headerCrc.getValue());
        assertThatThrownBy(() -> validator.validate(lie)).hasMessageContaining("PNG");
    }

    private static byte[] chunk(String type, byte[] payload) throws Exception {
        var bytes = new ByteArrayOutputStream();
        byte[] name = type.getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        bytes.write(ByteBuffer.allocate(4).putInt(payload.length).array());
        bytes.write(name);
        bytes.write(payload);
        var crc = new java.util.zip.CRC32();
        crc.update(name);
        crc.update(payload);
        bytes.write(ByteBuffer.allocate(4).putInt((int) crc.getValue()).array());
        return bytes.toByteArray();
    }

    @Test
    void refusesBadCrcChunkLengthsMissingEndAndUnknownCriticalChunk() throws Exception {
        byte[] valid = png(96, 0xff010203);
        byte[] badCrc = valid.clone();
        badCrc[29] ^= 1;
        assertThatThrownBy(() -> validator.validate(badCrc)).hasMessageContaining("PNG");
        for (int length : new int[] {-1, Integer.MAX_VALUE, valid.length}) {
            byte[] malformed = valid.clone();
            ByteBuffer.wrap(malformed).putInt(33, length);
            assertThatThrownBy(() -> validator.validate(malformed)).hasMessageContaining("PNG");
        }
        byte[] missingEnd = java.util.Arrays.copyOf(valid, valid.length - 12);
        assertThatThrownBy(() -> validator.validate(missingEnd)).hasMessageContaining("PNG");
        var unknown = new ByteArrayOutputStream();
        unknown.write(valid, 0, 33);
        unknown.write(chunk("ABCD", new byte[0])); // Valid CRC: rejection must be for the unknown critical type.
        unknown.write(valid, 33, valid.length - 33);
        assertThatThrownBy(() -> validator.validate(unknown.toByteArray())).hasMessageContaining("PNG");
    }

    @Test
    void refusesHighlyExpandingIdatWithValidHeaderAndChunkCrcs() throws Exception {
        byte[] valid = png(96, 0xff010203);
        var compressed = new ByteArrayOutputStream();
        try (var deflater = new java.util.zip.DeflaterOutputStream(compressed)) {
            // An otherwise valid opaque RGBA image followed by 4 MiB of expansion.
            // ImageIO accepts the image prefix; only bounded scanline validation rejects the surplus.
            byte[] row = new byte[1 + 96 * 4];
            for (int x = 0; x < 96; x++) row[1 + x * 4 + 3] = (byte) 255;
            for (int y = 0; y < 96; y++) deflater.write(row);
            deflater.write(new byte[4 * 1024 * 1024]);
        }
        var expanded = new ByteArrayOutputStream();
        expanded.write(valid, 0, 33);
        expanded.write(chunk("IDAT", compressed.toByteArray()));
        expanded.write(chunk("IEND", new byte[0]));
        byte[] fixture = expanded.toByteArray();
        assertThat(fixture.length).isLessThan(65536);
        assertThat(ImageIO.read(new java.io.ByteArrayInputStream(fixture)).getWidth())
                .isEqualTo(96);
        assertThatThrownBy(() -> validator.validate(fixture)).hasMessageContaining("PNG");
    }

    @Test
    void refusesInvalidImagesBeforeDecode() throws Exception {
        assertThatThrownBy(() -> validator.validate(new byte[65537])).hasMessageContaining("64 KB");
        assertThatThrownBy(() -> validator.validate(new byte[40])).hasMessageContaining("PNG");
        assertThatThrownBy(() -> validator.validate(png(97, 0xff6e96e6))).hasMessageContaining("PNG");
        assertThatThrownBy(() -> validator.validate(png(96, 0xfe6e96e6))).hasMessageContaining("PNG");
        assertThat(validator.validate(png(96, 0xff010203))).isNotEmpty();
        assertThatThrownBy(() -> validator.validate(png(20, 0xff010203))).hasMessageContaining("PNG");
        byte[] huge = png(96, 0xff6e96e6);
        ByteBuffer.wrap(huge).putInt(16, Integer.MAX_VALUE);
        assertThatThrownBy(() -> validator.validate(huge)).hasMessageContaining("PNG");
    }
}
