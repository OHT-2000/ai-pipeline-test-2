package com.marketplace.selling.application;

import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.domain.Result;
import java.util.Locale;
import org.springframework.stereotype.Component;

/**
 * Validates image type, magic bytes and dimensions without trusting the client (RULE-510).
 */
@Component
public class ImageInspector {

    private static final int MIN_DIMENSION = 400;
    private static final int MAX_DIMENSION = 6000;

    public record ImageInfo(String contentType, int width, int height, String extension) {
    }

    /**
     * Inspects a declared content type and file bytes.
     *
     * @param declaredType client-declared content type
     * @param bytes file bytes
     * @return validated image metadata or an unsupported-image error
     */
    public Result<ImageInfo> inspect(String declaredType, byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            return unsupported();
        }
        String detected = detect(bytes);
        if (detected == null || !matches(declaredType, detected)) {
            return unsupported();
        }
        int[] dimensions = dimensions(detected, bytes);
        if (dimensions == null) {
            return unsupported();
        }
        int width = dimensions[0];
        int height = dimensions[1];
        if (width < MIN_DIMENSION || width > MAX_DIMENSION || height < MIN_DIMENSION
                || height > MAX_DIMENSION) {
            return unsupported();
        }
        String extension = switch (detected) {
            case "image/png" -> ".png";
            case "image/webp" -> ".webp";
            default -> ".jpg";
        };
        return Result.ok(new ImageInfo(detected, width, height, extension));
    }

    private Result<ImageInfo> unsupported() {
        return Result.err(ErrorCode.MARKETPLACE_UNSUPPORTED_IMAGE,
                "Only JPEG, PNG and WebP images between 400x400 and 6000x6000 pixels are accepted");
    }

    private static boolean matches(String declaredType, String detected) {
        if (declaredType == null) {
            return false;
        }
        String normalized = declaredType.toLowerCase(Locale.ROOT).split(";", 2)[0].trim();
        if ("image/jpg".equals(normalized)) {
            normalized = "image/jpeg";
        }
        return normalized.equals(detected);
    }

    private static String detect(byte[] bytes) {
        if (startsWith(bytes, new byte[] {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A})) {
            return "image/png";
        }
        if (startsWith(bytes, new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF})) {
            return "image/jpeg";
        }
        if (bytes.length >= 12 && ascii(bytes, 0, "RIFF") && ascii(bytes, 8, "WEBP")) {
            return "image/webp";
        }
        return null;
    }

    private static int[] dimensions(String type, byte[] bytes) {
        return switch (type) {
            case "image/png" -> pngDimensions(bytes);
            case "image/jpeg" -> jpegDimensions(bytes);
            case "image/webp" -> webpDimensions(bytes);
            default -> null;
        };
    }

    private static int[] pngDimensions(byte[] bytes) {
        if (bytes.length < 24) {
            return null;
        }
        return new int[] {int32(bytes, 16), int32(bytes, 20)};
    }

    private static int[] jpegDimensions(byte[] bytes) {
        int index = 2;
        while (index + 9 < bytes.length) {
            if ((bytes[index] & 0xFF) != 0xFF) {
                index++;
                continue;
            }
            int marker = bytes[index + 1] & 0xFF;
            if (marker == 0xD8 || marker == 0xD9 || marker == 0x01 || (marker >= 0xD0 && marker <= 0xD7)) {
                index += 2;
                continue;
            }
            int length = ((bytes[index + 2] & 0xFF) << 8) | (bytes[index + 3] & 0xFF);
            if (length < 2 || index + 2 + length > bytes.length) {
                return null;
            }
            if (isStartOfFrame(marker)) {
                int height = ((bytes[index + 5] & 0xFF) << 8) | (bytes[index + 6] & 0xFF);
                int width = ((bytes[index + 7] & 0xFF) << 8) | (bytes[index + 8] & 0xFF);
                return new int[] {width, height};
            }
            index += 2 + length;
        }
        return null;
    }

    private static boolean isStartOfFrame(int marker) {
        return marker == 0xC0 || marker == 0xC1 || marker == 0xC2 || marker == 0xC3 || marker == 0xC5
                || marker == 0xC6 || marker == 0xC7 || marker == 0xC9 || marker == 0xCA || marker == 0xCB
                || marker == 0xCD || marker == 0xCE || marker == 0xCF;
    }

    private static int[] webpDimensions(byte[] bytes) {
        if (bytes.length < 30) {
            return null;
        }
        String chunk = new String(bytes, 12, 4, java.nio.charset.StandardCharsets.US_ASCII);
        if ("VP8X".equals(chunk)) {
            int width = 1 + uint24(bytes, 24);
            int height = 1 + uint24(bytes, 27);
            return new int[] {width, height};
        }
        if ("VP8L".equals(chunk) && (bytes[20] & 0xFF) == 0x2F) {
            int bits = (bytes[21] & 0xFF) | ((bytes[22] & 0xFF) << 8) | ((bytes[23] & 0xFF) << 16)
                    | ((bytes[24] & 0xFF) << 24);
            int width = (bits & 0x3FFF) + 1;
            int height = ((bits >>> 14) & 0x3FFF) + 1;
            return new int[] {width, height};
        }
        if ("VP8 ".equals(chunk) && (bytes[23] & 0xFF) == 0x9D && (bytes[24] & 0xFF) == 0x01
                && (bytes[25] & 0xFF) == 0x2A) {
            int width = ((bytes[26] & 0xFF) | ((bytes[27] & 0xFF) << 8)) & 0x3FFF;
            int height = ((bytes[28] & 0xFF) | ((bytes[29] & 0xFF) << 8)) & 0x3FFF;
            return new int[] {width, height};
        }
        return null;
    }

    private static int uint24(byte[] bytes, int offset) {
        return (bytes[offset] & 0xFF) | ((bytes[offset + 1] & 0xFF) << 8) | ((bytes[offset + 2] & 0xFF) << 16);
    }

    private static int int32(byte[] bytes, int offset) {
        return ((bytes[offset] & 0xFF) << 24) | ((bytes[offset + 1] & 0xFF) << 16)
                | ((bytes[offset + 2] & 0xFF) << 8) | (bytes[offset + 3] & 0xFF);
    }

    private static boolean startsWith(byte[] bytes, byte[] prefix) {
        if (bytes.length < prefix.length) {
            return false;
        }
        for (int i = 0; i < prefix.length; i++) {
            if (bytes[i] != prefix[i]) {
                return false;
            }
        }
        return true;
    }

    private static boolean ascii(byte[] bytes, int offset, String value) {
        if (bytes.length < offset + value.length()) {
            return false;
        }
        for (int i = 0; i < value.length(); i++) {
            if ((bytes[offset + i] & 0xFF) != value.charAt(i)) {
                return false;
            }
        }
        return true;
    }
}
