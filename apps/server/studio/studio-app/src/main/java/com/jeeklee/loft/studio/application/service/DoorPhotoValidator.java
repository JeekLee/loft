package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.studio.application.port.DoorPalette;
import com.jeeklee.loft.studio.domain.exception.StudioErrorCode;
import com.jeeklee.loft.studio.domain.model.DoorPhoto;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Arrays;
import javax.imageio.ImageIO;
import org.springframework.stereotype.Service;

/** Bounded PNG decoder: inspect the signature and IHDR before allocating an image. */
@Service
public class DoorPhotoValidator {
    private static final byte[] SIGNATURE = {(byte) 137, 80, 78, 71, 13, 10, 26, 10};
    private final DoorPalette palette;

    public DoorPhotoValidator(DoorPalette palette) {
        this.palette = palette;
    }

    public byte[] validate(byte[] bytes) {
        if (bytes.length > DoorPhoto.MAX_BYTES) throw ExceptionCreator.create(StudioErrorCode.DOOR_PHOTO_TOO_LARGE);
        if (bytes.length < 33 || !Arrays.equals(Arrays.copyOf(bytes, 8), SIGNATURE)) throw invalid();
        ByteBuffer header = ByteBuffer.wrap(bytes);
        if (header.getInt(8) != 13
                || header.getInt(12) != 0x49484452
                || header.getInt(16) != DoorPhoto.SIZE
                || header.getInt(20) != DoorPhoto.SIZE) throw invalid();
        validateChunks(bytes);
        validateScanlines(bytes);
        try {
            BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(decoderBytes(bytes)));
            if (decoded == null || decoded.getWidth() != DoorPhoto.SIZE || decoded.getHeight() != DoorPhoto.SIZE)
                throw invalid();
            var clean = new BufferedImage(DoorPhoto.SIZE, DoorPhoto.SIZE, BufferedImage.TYPE_INT_RGB);
            for (int y = 0; y < DoorPhoto.SIZE; y++)
                for (int x = 0; x < DoorPhoto.SIZE; x++) {
                    int argb = decoded.getRGB(x, y);
                    if ((argb >>> 24) != 255 || !palette.contains(argb & 0xffffff)) throw invalid();
                    clean.setRGB(x, y, argb);
                }
            var output = new ByteArrayOutputStream();
            if (!ImageIO.write(clean, "png", output)) throw invalid();
            return output.toByteArray();
        } catch (IOException | IllegalArgumentException e) {
            throw ExceptionCreator.create(StudioErrorCode.INVALID_DOOR_PHOTO, e);
        }
    }

    /** Check the bounded deflated payload too: a forged smaller IHDR must not silently crop larger scanlines. */
    private static void validateScanlines(byte[] bytes) {
        int depth = Byte.toUnsignedInt(bytes[24]);
        int color = Byte.toUnsignedInt(bytes[25]);
        int channels = switch (color) {
            case 0, 3 -> 1;
            case 2 -> 3;
            case 4 -> 2;
            case 6 -> 4;
            default -> 0;
        };
        boolean legalDepth = switch (color) {
            case 0 -> depth == 1 || depth == 2 || depth == 4 || depth == 8 || depth == 16;
            case 3 -> depth == 1 || depth == 2 || depth == 4 || depth == 8;
            case 2, 4, 6 -> depth == 8 || depth == 16;
            default -> false;
        };
        if (!legalDepth || bytes[26] != 0 || bytes[27] != 0 || (bytes[28] != 0 && bytes[28] != 1)) throw invalid();
        int expected = 0;
        if (bytes[28] == 0) expected = DoorPhoto.SIZE * (1 + (DoorPhoto.SIZE * channels * depth + 7) / 8);
        else {
            int[] startX = {0, 4, 0, 2, 0, 1, 0}, startY = {0, 0, 4, 0, 2, 0, 1};
            int[] stepX = {8, 8, 4, 4, 2, 2, 1}, stepY = {8, 8, 8, 4, 4, 2, 2};
            for (int pass = 0; pass < 7; pass++) {
                int width = (DoorPhoto.SIZE - startX[pass] + stepX[pass] - 1) / stepX[pass];
                int height = (DoorPhoto.SIZE - startY[pass] + stepY[pass] - 1) / stepY[pass];
                if (width > 0 && height > 0) expected += height * (1 + (width * channels * depth + 7) / 8);
            }
        }
        var compressed = new ByteArrayOutputStream();
        for (int offset = 8; offset < bytes.length; ) {
            int length = ByteBuffer.wrap(bytes).getInt(offset);
            if (ByteBuffer.wrap(bytes).getInt(offset + 4) == 0x49444154) compressed.write(bytes, offset + 8, length);
            offset += length + 12;
        }
        try (var input = new java.util.zip.InflaterInputStream(new ByteArrayInputStream(compressed.toByteArray()))) {
            if (input.readNBytes(expected + 1).length != expected) throw invalid();
        } catch (IOException e) {
            throw ExceptionCreator.create(StudioErrorCode.INVALID_DOOR_PHOTO, e);
        }
    }

    /** Never hand compressed text, profiles or other ancillary payloads to the decoder. Keep tRNS to check alpha. */
    private static byte[] decoderBytes(byte[] bytes) {
        var output = new ByteArrayOutputStream();
        output.write(bytes, 0, SIGNATURE.length);
        for (int offset = 8; offset < bytes.length; ) {
            int length = ByteBuffer.wrap(bytes).getInt(offset);
            int type = ByteBuffer.wrap(bytes).getInt(offset + 4);
            if (type == 0x49484452
                    || type == 0x504c5445
                    || type == 0x49444154
                    || type == 0x49454e44
                    || type == 0x74524e53) output.write(bytes, offset, length + 12);
            offset += length + 12;
        }
        return output.toByteArray();
    }

    private static void validateChunks(byte[] bytes) {
        int offset = 8;
        boolean ended = false;
        while (offset < bytes.length) {
            if (bytes.length - offset < 12) throw invalid();
            int length = ByteBuffer.wrap(bytes).getInt(offset);
            if (length < 0 || length > bytes.length - offset - 12) throw invalid();
            var crc = new java.util.zip.CRC32();
            crc.update(bytes, offset + 4, length + 4);
            if ((int) crc.getValue() != ByteBuffer.wrap(bytes).getInt(offset + 8 + length)) throw invalid();
            int type = ByteBuffer.wrap(bytes).getInt(offset + 4);
            if ((type & 0x20000000) == 0
                    && type != 0x49484452
                    && type != 0x504c5445
                    && type != 0x49444154
                    && type != 0x49454e44) throw invalid();
            if (type == 0x49484452 && offset != 8) throw invalid();
            offset += length + 12;
            if (type == 0x49454e44) {
                if (length != 0 || offset != bytes.length) throw invalid();
                ended = true;
            }
        }
        if (!ended) throw invalid();
    }

    private static RuntimeException invalid() {
        return ExceptionCreator.create(StudioErrorCode.INVALID_DOOR_PHOTO);
    }
}
