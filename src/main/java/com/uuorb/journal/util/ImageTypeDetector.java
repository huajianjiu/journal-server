package com.uuorb.journal.util;

import java.nio.charset.StandardCharsets;

public final class ImageTypeDetector {

    private ImageTypeDetector() {
    }

    /**
     * 只根据文件魔数识别格式，不信任扩展名或客户端声明的 MIME。
     */
    public static String detectMimeType(byte[] bytes) {
        if (bytes == null) {
            return null;
        }
        if (startsWith(bytes, new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF})) {
            return "image/jpeg";
        }
        if (startsWith(bytes, new byte[]{
                (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
        })) {
            return "image/png";
        }
        if (bytes.length >= 6) {
            String gif = new String(bytes, 0, 6, StandardCharsets.US_ASCII);
            if ("GIF87a".equals(gif) || "GIF89a".equals(gif)) {
                return "image/gif";
            }
        }
        if (bytes.length >= 12
                && startsWith(bytes, "RIFF".getBytes(StandardCharsets.US_ASCII))
                && matchesAt(bytes, "WEBP".getBytes(StandardCharsets.US_ASCII), 8)) {
            return "image/webp";
        }
        return null;
    }

    private static boolean startsWith(byte[] value, byte[] prefix) {
        return matchesAt(value, prefix, 0);
    }

    private static boolean matchesAt(byte[] value, byte[] expected, int offset) {
        if (value.length < offset + expected.length) {
            return false;
        }
        for (int index = 0; index < expected.length; index++) {
            if (value[offset + index] != expected[index]) {
                return false;
            }
        }
        return true;
    }
}
